import Foundation
import Network

/// 代理设置：直连被墙且代理 App 未以 VPN 全局模式接管时，
/// 自动探测本机常见代理端口（Shadowrocket/Quantumult/Surge/Stash 等）
/// 并让 URLSession 走 HTTP 代理；也支持我的页手动填写。
enum ProxyStore {
    private static let defaults = UserDefaults.standard

    static var enabled: Bool {
        get { defaults.bool(forKey: "proxy.enabled") }
        set { defaults.set(newValue, forKey: "proxy.enabled") }
    }

    static var host: String {
        get { defaults.string(forKey: "proxy.host") ?? "127.0.0.1" }
        set { defaults.set(newValue, forKey: "proxy.host") }
    }

    static var port: Int {
        get { defaults.integer(forKey: "proxy.port") }
        set { defaults.set(newValue, forKey: "proxy.port") }
    }

    static var summary: String {
        enabled && port > 0 ? "\(host):\(port)" : "未启用（直连/系统 VPN）"
    }

    static func enable(host: String, port: Int) {
        self.host = host
        self.port = port
        enabled = true
        NetSession.resetSessions()
        AppLog.info("Proxy", "已启用代理 \(host):\(port)")
    }

    static func disable() {
        enabled = false
        NetSession.resetSessions()
        AppLog.info("Proxy", "已停用代理，恢复直连/系统 VPN")
    }
}

/// 统一 URLSession 工厂 + 只取响应头的连通探测 + 网络诊断。
enum NetSession {
    private static var cached: URLSession?
    private static let lock = NSLock()

    /// 全 App 共用会话（代理设置变化时重建）。
    static var shared: URLSession {
        lock.lock()
        defer { lock.unlock() }
        if let cached = cached { return cached }
        let session = makeSession(proxy: ProxyStore.enabled && ProxyStore.port > 0
            ? (ProxyStore.host, ProxyStore.port) : nil)
        cached = session
        return session
    }

    static func resetSessions() {
        lock.lock()
        cached?.invalidateAndCancel()
        cached = nil
        lock.unlock()
    }

    static func makeSession(proxy: (String, Int)?) -> URLSession {
        let config = URLSessionConfiguration.default
        config.timeoutIntervalForRequest = 20
        config.timeoutIntervalForResource = 40
        config.httpMaximumConnectionsPerHost = 6
        config.httpCookieStorage = .shared
        config.httpShouldSetCookies = true
        config.allowsCellularAccess = true
        config.waitsForConnectivity = false
        // 老站点 TLS 版本低，放宽最低版本避免握手失败（ATS 已允许任意加载）。
        config.tlsMinimumSupportedProtocolVersion = .TLSv10
        if let (host, port) = proxy {
            // iOS 无 kCFNetworkProxiesHTTPS* 常量（macOS 专有），用等价字符串键。
            config.connectionProxyDictionary = [
                "HTTPEnable": 1,
                "HTTPProxy": host,
                "HTTPPort": port,
                "HTTPSEnable": 1,
                "HTTPSProxy": host,
                "HTTPSPort": port
            ]
        }
        return URLSession(configuration: config)
    }

    struct ProbeResult {
        var status: Int?
        var ms: Int
        var error: NSError?
        var ok: Bool { status != nil }
    }

    /// 连通探测：拿到响应头即取消，不下载正文。
    /// 旧实现 Range: bytes=0-0 下载正文，部分 CDN/WAF 对 Range 返回
    /// 416 或直接断开，蜂窝下还会把整页下完才返回，全部误报失败。
    static func probe(_ urlString: String, proxy: (String, Int)? = nil,
                      timeout: TimeInterval = 12) async -> ProbeResult {
        guard let url = URL(string: urlString) else {
            return ProbeResult(status: nil, ms: 0,
                               error: NSError(domain: NSURLErrorDomain, code: NSURLErrorBadURL))
        }
        var request = URLRequest(url: url, timeoutInterval: timeout)
        request.cachePolicy = .reloadIgnoringLocalCacheData
        // 按 iPhone Safari 导航请求方式探测，与 Safari 打开站点测试一致。
        ExtAPI.applySafariHeaders(&request)

        let session = proxy == nil && !ProxyStore.enabled
            ? shared : makeSession(proxy: proxy ?? (ProxyStore.host, ProxyStore.port))
        let start = Date()
        let delegate = ProbeDelegate()
        ProbeDelegate.retain(delegate)
        let task = session.dataTask(with: request)
        task.delegate = delegate
        return await withCheckedContinuation { continuation in
            delegate.continuation = continuation
            delegate.start = start
            task.resume()
        }
    }
}

/// 探测任务代理：响应头到达即判定连通并取消下载。
private final class ProbeDelegate: NSObject, URLSessionDataDelegate {
    var continuation: CheckedContinuation<NetSession.ProbeResult, Never>?
    var start = Date()
    private var finished = false

    // task.delegate 为弱引用，探测期间强持有防提前释放。
    private static var active: [ObjectIdentifier: ProbeDelegate] = [:]
    private static let activeLock = NSLock()

    static func retain(_ delegate: ProbeDelegate) {
        activeLock.lock()
        active[ObjectIdentifier(delegate)] = delegate
        activeLock.unlock()
    }

    private func release() {
        Self.activeLock.lock()
        Self.active.removeValue(forKey: ObjectIdentifier(self))
        Self.activeLock.unlock()
    }

    private func finish(status: Int?, error: NSError?) {
        guard !finished else { return }
        finished = true
        let ms = Int(Date().timeIntervalSince(start) * 1000)
        continuation?.resume(returning: NetSession.ProbeResult(
            status: status, ms: ms, error: error))
        continuation = nil
        release()
    }

    func urlSession(_ session: URLSession, dataTask: URLSessionDataTask,
                    didReceive response: URLResponse,
                    completionHandler: @escaping (URLSession.ResponseDisposition) -> Void) {
        let status = (response as? HTTPURLResponse)?.statusCode
        completionHandler(.cancel)
        finish(status: status, error: nil)
    }

    func urlSession(_ session: URLSession, task: URLSessionTask,
                    didCompleteWithError error: Error?) {
        // 主动取消（已拿到响应头）不算失败，finish 已先行返回。
        if let error = error, (error as NSError).code != NSURLErrorCancelled {
            finish(status: nil, error: error as NSError)
        } else {
            finish(status: nil, error: nil)
        }
    }
}

/// 网络诊断：路径/系统代理/DNS/对照站点/本地代理扫描，全部写日志。
enum NetDiag {
    /// NSURLError 中文解释 + 处理建议。
    static func explain(_ error: NSError) -> String {
        guard error.domain == NSURLErrorDomain else { return "" }
        switch error.code {
        case NSURLErrorNotConnectedToInternet:
            return "无网络连接：检查 Wi-Fi/蜂窝数据，或代理 App 是否断开"
        case NSURLErrorDataNotAllowed:
            return "蜂窝数据被禁用：设置>蜂窝网络>123AV 允许使用数据"
        case NSURLErrorTimedOut:
            return "超时：站点被墙或代理未接管，请开代理/VPN 后重试"
        case NSURLErrorCannotFindHost, NSURLErrorDNSLookupFailed:
            return "DNS 解析失败：域名被污染或无网络，请开代理/VPN"
        case NSURLErrorCannotConnectToHost:
            return "无法连接服务器：IP 被墙或代理未接管，请开代理/VPN"
        case NSURLErrorNetworkConnectionLost:
            return "连接被重置：疑似被墙干扰，请开代理/VPN"
        case NSURLErrorSecureConnectionFailed, NSURLErrorServerCertificateUntrusted,
             NSURLErrorServerCertificateHasBadDate, NSURLErrorServerCertificateHasUnknownRoot,
             NSURLErrorServerCertificateNotYetValid, NSURLErrorClientCertificateRejected:
            return "TLS 握手/证书失败：疑似被墙干扰或中间人，请开代理/VPN"
        case NSURLErrorInternationalRoamingOff:
            return "国际漫游关闭导致无数据"
        case NSURLErrorCallIsActive:
            return "通话中数据不可用"
        default:
            return ""
        }
    }

    static func pathSummary() async -> String {
        await withCheckedContinuation { continuation in
            let monitor = NWPathMonitor()
            var done = false
            monitor.pathUpdateHandler = { path in
                guard !done else { return }
                done = true
                var parts = ["status=\(path.status)"]
                if path.usesInterfaceType(.wifi) { parts.append("Wi-Fi") }
                if path.usesInterfaceType(.cellular) { parts.append("蜂窝") }
                if path.usesInterfaceType(.wiredEthernet) { parts.append("有线") }
                if path.isExpensive { parts.append("计费网络") }
                if path.isConstrained { parts.append("低数据模式") }
                let names = path.availableInterfaces.map { "\($0.type):\($0.name)" }
                parts.append("interfaces=\(names.joined(separator: ","))")
                monitor.cancel()
                continuation.resume(returning: parts.joined(separator: " "))
            }
            monitor.start(queue: DispatchQueue(label: "netdiag.path"))
        }
    }

    static func systemProxySummary() -> String {
        guard let settings = CFNetworkCopySystemProxySettings()?.takeRetainedValue()
                as? [String: Any] else { return "无" }
        let httpOn = (settings["HTTPEnable"] as? Int) == 1
        let httpsOn = (settings["HTTPSEnable"] as? Int) == 1
        if httpOn || httpsOn {
            let host = settings["HTTPProxy"] as? String ?? "?"
            let port = settings["HTTPPort"] as? Int ?? 0
            return "系统代理 \(host):\(port)"
        }
        return "无系统代理（VPN 全局模式不显示在此）"
    }

    static func dnsResolve(_ host: String) -> String {
        var hints = addrinfo()
        hints.ai_family = AF_UNSPEC
        hints.ai_socktype = SOCK_STREAM
        var result: UnsafeMutablePointer<addrinfo>?
        let code = getaddrinfo(host, "443", &hints, &result)
        guard code == 0, let first = result else {
            return "解析失败 gai=\(code)"
        }
        defer { freeaddrinfo(result) }
        var addresses: [String] = []
        var node: UnsafeMutablePointer<addrinfo>? = first
        while let current = node, addresses.count < 4 {
            var buffer = [CChar](repeating: 0, count: Int(NI_MAXHOST))
            if getnameinfo(current.pointee.ai_addr, current.pointee.ai_addrlen,
                           &buffer, socklen_t(buffer.count), nil, 0, NI_NUMERICHOST) == 0 {
                addresses.append(String(cString: buffer))
            }
            node = current.pointee.ai_next
        }
        return addresses.isEmpty ? "无地址" : addresses.joined(separator: ", ")
    }

    /// 常见代理 App 本地端口（Shadowrocket/Quantumult X/Surge/Stash/Clash 等）。
    static let commonProxyPorts = [1080, 1087, 7890, 7891, 7897, 6152, 6153,
                                   8888, 10809, 20171, 33210, 9090, 8118, 1081]

    static func scanLocalProxyPorts() async -> [Int] {
        await withTaskGroup(of: Int?.self) { group in
            for port in commonProxyPorts {
                group.addTask { await isPortOpen(port) ? port : nil }
            }
            var open: [Int] = []
            for await result in group {
                if let port = result { open.append(port) }
            }
            return open.sorted()
        }
    }

    private static func isPortOpen(_ port: Int) async -> Bool {
        await withCheckedContinuation { continuation in
            let connection = NWConnection(
                host: "127.0.0.1",
                port: NWEndpoint.Port(rawValue: UInt16(port))!,
                using: .tcp)
            var done = false
            let finish: (Bool) -> Void = { value in
                guard !done else { return }
                done = true
                connection.cancel()
                continuation.resume(returning: value)
            }
            connection.stateUpdateHandler = { state in
                switch state {
                case .ready: finish(true)
                case .failed, .cancelled: finish(false)
                default: break
                }
            }
            connection.start(queue: DispatchQueue(label: "netdiag.scan"))
            DispatchQueue.global().asyncAfter(deadline: .now() + 0.5) { finish(false) }
        }
    }

    /// 一键诊断：结论摘要返回 UI，明细全部写日志。
    /// 直连 123AV 失败但发现本地代理可用时自动启用代理。
    static func runDiagnostics() async -> String {
        AppLog.info("Diag", "开始网络诊断 \(AppLog.environmentSummary())")
        var lines: [String] = []

        let path = await pathSummary()
        AppLog.info("Diag", "网络路径 \(path)")
        lines.append("网络：\(path)")

        let proxySettings = systemProxySummary()
        AppLog.info("Diag", "系统代理 \(proxySettings)；App 代理 \(ProxyStore.summary)")
        lines.append(proxySettings)

        for host in ["123av.com", "missav.ws", "www.baidu.com"] {
            let dns = dnsResolve(host)
            AppLog.info("Diag", "DNS \(host) -> \(dns)")
        }

        let controls: [(String, String)] = [
            ("苹果连通性", "https://www.apple.com/library/test/success.html"),
            ("百度", "https://www.baidu.com/"),
            ("123AV", "https://123av.com/cn"),
            ("MissAV", "https://missav.ws/")
        ]
        var direct123OK = false
        var anyControlOK = false
        for (name, url) in controls {
            let result = await NetSession.probe(url)
            if let status = result.status {
                AppLog.info("Diag", "\(name) \(url) HTTP \(status) \(result.ms)ms")
                lines.append("\(name)：通（\(result.ms)ms）")
                if name == "123AV" { direct123OK = true }
                if name == "苹果连通性" || name == "百度" { anyControlOK = true }
            } else if let error = result.error {
                AppLog.error("Diag", "\(name) \(url)", error)
                lines.append("\(name)：不通（\(explain(error))）")
            } else {
                AppLog.warn("Diag", "\(name) \(url) 无响应")
                lines.append("\(name)：不通")
            }
        }

        if !direct123OK {
            let ports = await scanLocalProxyPorts()
            AppLog.info("Diag", "本地代理端口扫描结果 \(ports)")
            var adopted = false
            for port in ports {
                let viaProxy = await NetSession.probe(
                    "https://123av.com/cn", proxy: ("127.0.0.1", port))
                if let status = viaProxy.status {
                    AppLog.info("Diag", "经本地代理 127.0.0.1:\(port) 访问 123AV HTTP \(status) \(viaProxy.ms)ms，自动启用")
                    ProxyStore.enable(host: "127.0.0.1", port: port)
                    lines.append("已自动启用本地代理 127.0.0.1:\(port)，站点应可连接")
                    adopted = true
                    break
                } else if let error = viaProxy.error {
                    AppLog.error("Diag", "经本地代理 127.0.0.1:\(port) 访问 123AV", error)
                }
            }
            if !adopted {
                if ports.isEmpty {
                    lines.append("未发现本地代理：请打开代理/VPN App 并切全局或规则含本站点后重试")
                } else {
                    lines.append("本地代理端口 \(ports) 均无法访问 123AV：检查代理节点/规则")
                }
                if !anyControlOK {
                    lines.append("对照站点也不通：先检查蜂窝数据权限与网络本身")
                }
            }
        }
        AppLog.info("Diag", "诊断结束：\(lines.joined(separator: "；"))")
        return lines.joined(separator: "\n")
    }

    /// 抓取失败时的一次性自愈：直连失败且未启用代理时，
    /// 扫描本地代理并验证，成功则启用（后续请求自动走代理）。
    private static var autoHealTried = false
    private static let healLock = NSLock()

    static func autoHealProxyIfNeeded() async -> Bool {
        healLock.lock()
        if autoHealTried || ProxyStore.enabled {
            healLock.unlock()
            return ProxyStore.enabled
        }
        autoHealTried = true
        healLock.unlock()

        let ports = await scanLocalProxyPorts()
        AppLog.info("Proxy", "直连失败，自动探测本地代理端口 \(ports)")
        for port in ports {
            let result = await NetSession.probe(
                "https://123av.com/cn", proxy: ("127.0.0.1", port), timeout: 8)
            if result.ok {
                ProxyStore.enable(host: "127.0.0.1", port: port)
                return true
            }
        }
        AppLog.warn("Proxy", "未找到可用本地代理，保持直连（请开代理/VPN 全局模式）")
        return false
    }
}

/// 线路发现（借鉴 AvPlay 的 WebViewLineDiscovery 策略，不复制其代码）：
/// 每站候选线路 = 主域 + 已知镜像 + www/裸域变体，并发只取响应头探测，
/// 选最快可达线路持久化；抓取失败时重新发现并换线重试。
enum LineDiscovery {
    static func candidates(for config: ExtSiteConfig) -> [String] {
        var list = [config.baseUrl] + config.mirrors
        for base in list {
            guard let host = URL(string: base)?.host else { continue }
            if host.hasPrefix("www.") {
                list.append(base.replacingOccurrences(of: "://\(host)", with: "://\(String(host.dropFirst(4)))"))
            } else if host.filter({ $0 == "." }).count == 1 {
                list.append(base.replacingOccurrences(of: "://\(host)", with: "://www.\(host)"))
            }
        }
        var seen = Set<String>()
        return list.filter { seen.insert($0).inserted }
    }

    static func preferred(for config: ExtSiteConfig) -> String? {
        UserDefaults.standard.string(forKey: "line.\(config.siteId)")
    }

    /// 并发探测全部候选线路，返回最快可达者并持久化。
    static func discover(for config: ExtSiteConfig) async -> String? {
        let cands = candidates(for: config)
        guard cands.count > 1 else { return cands.first }
        let best = await withTaskGroup(of: (String, Int)?.self) { group in
            for cand in cands {
                group.addTask {
                    let r = await NetSession.probe(cand)
                    return r.status != nil ? (cand, r.ms) : nil
                }
            }
            var winner: (String, Int)?
            for await result in group {
                if let result, winner == nil || result.1 < winner!.1 { winner = result }
            }
            return winner
        }
        if let best {
            UserDefaults.standard.set(best.0, forKey: "line.\(config.siteId)")
            AppLog.info("Line", "\(config.displayName) 线路发现选 \(best.0) \(best.1)ms（候选\(cands.count)条）")
            return best.0
        }
        AppLog.warn("Line", "\(config.displayName) 全部\(cands.count)条线路不可达")
        return nil
    }
}
