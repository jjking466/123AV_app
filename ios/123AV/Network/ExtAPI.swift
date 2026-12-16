import CommonCrypto
import Foundation

/// 外部站点网络与解析层：与安卓 v1.1.4 ExternalSiteScreen.kt 逻辑对齐。
/// 直连站 URLSession 抓取 + 正则解析；WebView 站走 WebExtractor 隐藏提取。
enum ExtAPI {
    /// iPhone Safari UA：与真机 Safari 测试一致，避免站点按安卓 UA 拦截/跳转。
    static let ua = "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Mobile/15E148 Safari/604.1"

    /// Safari 导航请求头对齐（Accept/语言/Sec-Fetch），连接检测与抓取共用。
    static func applySafariHeaders(_ request: inout URLRequest) {
        request.setValue(ua, forHTTPHeaderField: "User-Agent")
        request.setValue("text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
                         forHTTPHeaderField: "Accept")
        request.setValue("zh-CN,zh-Hans;q=0.9", forHTTPHeaderField: "Accept-Language")
        request.setValue("document", forHTTPHeaderField: "Sec-Fetch-Dest")
        request.setValue("navigate", forHTTPHeaderField: "Sec-Fetch-Mode")
        request.setValue("none", forHTTPHeaderField: "Sec-Fetch-Site")
        request.setValue("?1", forHTTPHeaderField: "Sec-Fetch-User")
        request.setValue("1", forHTTPHeaderField: "Upgrade-Insecure-Requests")
    }

    private static var session: URLSession { NetSession.shared }

    // MARK: - 基础工具

    static func regexMatches(_ pattern: String, in text: String) -> [NSTextCheckingResult] {
        guard let regex = try? NSRegularExpression(
            pattern: pattern, options: [.dotMatchesLineSeparators, .caseInsensitive]
        ) else { return [] }
        return regex.matches(in: text, range: NSRange(text.startIndex..<text.endIndex, in: text))
    }

    static func firstMatch(_ pattern: String, in text: String) -> NSTextCheckingResult? {
        regexMatches(pattern, in: text).first
    }

    static func group(_ result: NSTextCheckingResult, _ index: Int, in text: String) -> String {
        guard index < result.numberOfRanges,
              let range = Range(result.range(at: index), in: text) else { return "" }
        return String(text[range])
    }

    static func firstGroup(_ pattern: String, in text: String, _ index: Int = 1) -> String? {
        guard let match = firstMatch(pattern, in: text) else { return nil }
        let value = group(match, index, in: text)
        return value.isEmpty ? nil : value
    }

    static func stripTags(_ html: String) -> String { HTMLParser.stripTags(html) }

    static func encodeQuery(_ text: String) -> String {
        var allowed = CharacterSet.urlQueryAllowed
        allowed.remove(charactersIn: "&=+")
        return text.addingPercentEncoding(withAllowedCharacters: allowed) ?? text
    }

    // MARK: - 镜像与抓取

    /// 手动选择的镜像（siteId -> baseUrl），与安卓 MirrorOverride 一致。
    static var mirrorOverride: [String: String] {
        get { UserDefaults.standard.dictionary(forKey: "mirror.override") as? [String: String] ?? [:] }
        set { UserDefaults.standard.set(newValue, forKey: "mirror.override") }
    }

    static func applyMirror(_ config: ExtSiteConfig, _ url: String) -> String {
        // 手动镜像优先，其次线路发现持久化的最优线路。
        guard let mirror = mirrorOverride[config.siteId] ?? LineDiscovery.preferred(for: config),
              mirror != config.baseUrl, url.hasPrefix(config.baseUrl) else {
            return url
        }
        return mirror + String(url.dropFirst(config.baseUrl.count))
    }

    /// 非 UTF-8 页面（GBK/Shift-JIS 等）兜底解码，避免整页判失败。
    static func decodeHTML(_ data: Data) -> String? {
        if let s = String(data: data, encoding: .utf8), !s.isEmpty { return s }
        for enc in [String.Encoding.shiftJIS, .isoLatin1] {
            if let s = String(data: data, encoding: enc), !s.isEmpty { return s }
        }
        return nil
    }

    /// 可用性探测：任意 HTTP 响应（含 403 验证页）算连通，返回耗时毫秒。
    /// 旧实现 35 站并发下载整页正文，蜂窝网络下互相挤占带宽全部超时误报
    /// 「连接失败」；改 Range 只取首字节 + 10 秒超时 + 失败重试一次 +
    /// www/裸域互换再试。
    static func probe(_ urlString: String) async -> Int? {
        AppLog.debug("Probe", "开始探测 \(urlString) 代理=\(ProxyStore.summary)")
        var candidates = [urlString]
        if let host = URL(string: urlString)?.host {
            if host.hasPrefix("www.") {
                candidates.append(urlString.replacingOccurrences(
                    of: "://\(host)", with: "://\(String(host.dropFirst(4)))"))
            } else if host.filter({ $0 == "." }).count == 1 {
                candidates.append(urlString.replacingOccurrences(
                    of: "://\(host)", with: "://www.\(host)"))
            }
        }
        for candidate in candidates {
            for attempt in 0..<2 {
                let result = await NetSession.probe(candidate)
                if let status = result.status {
                    AppLog.info("Probe", "\(candidate) HTTP \(status) \(result.ms)ms")
                    return result.ms
                }
                if let error = result.error {
                    AppLog.error("Probe", "\(candidate) 第\(attempt + 1)次", error)
                } else {
                    AppLog.warn("Probe", "\(candidate) 第\(attempt + 1)次无响应")
                }
            }
        }
        AppLog.error("Probe", "\(urlString) 全部探测失败（Safari 方式请求仍不通，多为被墙/代理未接管）")
        return nil
    }

    static func fetchRaw(_ urlString: String, referer: String? = nil) async -> String? {
        for attempt in 0..<2 {
            if let html = await fetchRawOnce(urlString, referer: referer) { return html }
            if attempt == 0 { try? await Task.sleep(nanoseconds: 500_000_000) }
        }
        // 直连失败自愈：发现可用本地代理（代理 App 未全局接管）则启用后重试一次。
        if await NetDiag.autoHealProxyIfNeeded(),
           let html = await fetchRawOnce(urlString, referer: referer) {
            AppLog.info("Fetch", "启用本地代理后抓取成功 \(urlString)")
            return html
        }
        return nil
    }

    private static func fetchRawOnce(_ urlString: String, referer: String? = nil) async -> String? {
        // 分类路径含中文（如肉视频 /t/國產AV）时 URL(string:) 直接返回 nil，
        // 必须先百分号编码非 ASCII，否则整站列表判失败。
        var allowed = CharacterSet.urlFragmentAllowed
        allowed.insert(charactersIn: "%[]")
        let encoded = urlString.replacingOccurrences(of: " ", with: "%20")
            .addingPercentEncoding(withAllowedCharacters: allowed) ?? urlString
        guard let url = URL(string: encoded) else {
            AppLog.error("Fetch", "URL 无效 \(urlString)")
            return nil
        }
        var request = URLRequest(url: url)
        // Safari 请求头对齐；中文 Accept-Language 亦满足 MJV 下发播放源要求。
        applySafariHeaders(&request)
        if let referer = referer { request.setValue(referer, forHTTPHeaderField: "Referer") }
        if urlString.contains("mjv001.com") {
            request.setValue("YES_Eighteen=IamOverEighteenYearsOld", forHTTPHeaderField: "Cookie")
        }
        let start = Date()
        do {
            let (data, response) = try await session.data(for: request)
            let ms = Int(Date().timeIntervalSince(start) * 1000)
            guard let http = response as? HTTPURLResponse else {
                AppLog.error("Fetch", "\(urlString) 非 HTTP 响应")
                return nil
            }
            guard (200..<400).contains(http.statusCode) else {
                AppLog.warn("Fetch", "\(urlString) HTTP \(http.statusCode) \(data.count)字节 \(ms)ms")
                return nil
            }
            guard let html = decodeHTML(data) else {
                AppLog.error("Fetch", "\(urlString) HTTP \(http.statusCode) 内容解码失败 \(data.count)字节")
                return nil
            }
            AppLog.debug("Fetch", "\(urlString) HTTP \(http.statusCode) \(data.count)字节 \(ms)ms")
            return decodeDocumentWrite(html)
        } catch {
            AppLog.error("Fetch", urlString, error)
            return nil
        }
    }

    /// 解 document.write(decodeURIComponent(atob("..."))) 整页混淆
    /// （无限臀山实测），否则直连解析不到任何条目只能卡 WebView 提取。
    static func decodeDocumentWrite(_ html: String) -> String {
        guard html.contains("document.write"), html.contains("atob") else { return html }
        var decoded = html
        for match in regexMatches(#"atob\(\s*[\"']([A-Za-z0-9+/=\s]+)[\"']\s*\)"#, in: html) {
            let b64 = group(match, 1, in: html)
                .replacingOccurrences(of: "\n", with: "")
                .replacingOccurrences(of: " ", with: "")
            guard let data = Data(base64Encoded: b64),
                  let text = String(data: data, encoding: .utf8) else { continue }
            decoded += text.removingPercentEncoding ?? text
        }
        return decoded
    }

    /// 主站失败自动切换镜像域名重试（www/裸域/cn 互换），与安卓一致。
    static func fetch(_ urlString: String, referer: String? = nil) async -> String? {
        if let html = await fetchRaw(urlString, referer: referer) { return html }
        guard let host = URL(string: urlString)?.host else { return nil }
        var altHosts: [String] = []
        if host.hasPrefix("www.") {
            altHosts.append(String(host.dropFirst(4)))
        } else if host.filter({ $0 == "." }).count == 1 {
            altHosts.append("www." + host)
        }
        if host.hasPrefix("cn.") { altHosts.append(String(host.dropFirst(3))) }
        for alt in altHosts {
            let altUrl = urlString.replacingOccurrences(of: "://\(host)", with: "://\(alt)")
            if let html = await fetchRaw(altUrl, referer: referer) { return html }
        }
        return nil
    }

    static func postJSON(_ urlString: String, body: String, referer: String) async -> String? {
        guard let url = URL(string: urlString) else { return nil }
        var request = URLRequest(url: url)
        request.httpMethod = "POST"
        request.httpBody = body.data(using: .utf8)
        request.setValue(ua, forHTTPHeaderField: "User-Agent")
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.setValue("zh-CN,zh;q=0.9", forHTTPHeaderField: "Accept-Language")
        request.setValue(referer, forHTTPHeaderField: "Referer")
        do {
            let (data, response) = try await session.data(for: request)
            guard let http = response as? HTTPURLResponse,
                  (200..<300).contains(http.statusCode) else {
                AppLog.warn("Fetch", "POST \(urlString) HTTP \((response as? HTTPURLResponse)?.statusCode ?? -1)")
                return nil
            }
            return decodeHTML(data)
        } catch {
            AppLog.error("Fetch", "POST \(urlString)", error)
            return nil
        }
    }

    // MARK: - URL 构造（与安卓 extListUrl / extDetailUrl 一致）

    static func listUrl(_ config: ExtSiteConfig, category: ExtCategory,
                        keyword: String?, page: Int) -> String {
        let enc = keyword.map { encodeQuery($0) }
        let url: String
        switch config.kind {
        case .aplovesoon:
            let base = enc != nil ? "\(config.baseUrl)/search/?q=\(enc!)" : config.baseUrl + category.path
            url = page > 1 ? base + (base.contains("?") ? "&" : "?") + "page=\(page)" : base
        case .hohoj:
            let base = enc != nil ? "\(config.baseUrl)/search?text=\(enc!)" : config.baseUrl + category.path
            url = page > 1 ? base + (base.contains("?") ? "&" : "?") + "p=\(page)" : base
        case .javdb:
            let base = enc != nil ? "\(config.baseUrl)/search?q=\(enc!)&f=all" : config.baseUrl + category.path
            url = page > 1 ? base + (base.contains("?") ? "&" : "?") + "page=\(page)" : base
        case .helloav:
            let label = category.path.hasPrefix("/label/")
                ? String(category.path.dropFirst("/label/".count)) : nil
            var params = ["limit=30", "offset=\(30 * (page - 1))", "sort_by=id",
                          "order_by=desc", "with_images=true"]
            if let label = label { params.append("labels=\(label)") }
            if let enc = enc { params.append("word=\(enc)") }
            url = "\(config.baseUrl)/api/content?" + params.joined(separator: "&")
        case .missav:
            let base = enc != nil
                ? "\(config.baseUrl)/cn/search/\(enc!)" : config.baseUrl + category.path
            url = page > 1 ? base + "?page=\(page)" : base
        default:
            let base = enc != nil
                ? config.baseUrl + config.searchPath.replacingOccurrences(of: "{q}", with: enc!)
                : config.baseUrl + category.path
            if page <= 1 {
                url = base
            } else {
                switch config.pageStyle {
                case "mjv_list":
                    url = base.replacingOccurrences(
                        of: #"/\d+\.html$"#, with: "/\(page).html", options: .regularExpression)
                case "wmb_page":
                    url = trimSlash(base) + "/page-\(page).html"
                case "javbus_page":
                    url = trimSlash(base) + "/page/\(page)"
                case "kanav_page":
                    url = base.replacingOccurrences(
                        of: #"\.html$"#, with: "/page/\(page).html", options: .regularExpression)
                case "path_page":
                    url = trimSlash(base) + "/page/\(page)/"
                case "kvs_page":
                    url = trimSlash(base) + "/\(page)/"
                case "zero_page":
                    url = base + (base.contains("?") ? "&" : "?") + "page=\(page - 1)"
                case "query_p":
                    url = base + (base.contains("?") ? "&" : "?") + "p=\(page)"
                default:
                    url = base + (base.contains("?") ? "&" : "?") + "page=\(page)"
                }
            }
        }
        return applyMirror(config, url)
    }

    private static func trimSlash(_ text: String) -> String {
        var result = text
        while result.hasSuffix("/") { result = String(result.dropLast()) }
        return result
    }

    static func detailUrl(_ config: ExtSiteConfig, rawId: String) -> String {
        applyMirror(config, config.baseUrl + config.detailPath.replacingOccurrences(of: "{id}", with: rawId))
    }
}

// MARK: - 列表解析

extension ExtAPI {
    static let skipSlugs: Set<String> = [
        "page", "category", "tag", "search", "login", "register", "contact",
        "about", "dmca", "privacy", "terms", "feed", "author",
        "24-hours", "3-day", "7-day", "censored", "uncensored", "reducing-mosaic",
        "genre", "star", "actresses", "western", "doc", "driver-verify", "series",
        "director", "studio", "label", "models", "model", "actress", "actors"
    ]

    static let junkTitles: Set<String> = [
        "中字可播放", "terms", "privacy", "support", "pornstars", "categories",
        "popular scenes", "node", "list", "色情網站大全", "色情网站大全",
        "影片標籤", "影片标签", "热门标签", "熱門標籤", "热门搜索", "熱門搜索",
        "影片主题", "影片主題", "真人视讯", "真人視訊", "item-collection-order",
        "免费和高级用户", "免費和高級用戶", "2257", "top-1", "sod", "2024",
        "一本道", "censored", "uncensored", "amateur", "premium", "login",
        "sign up", "home", "首页", "首頁", "全部", "更多", "查看更多"
    ]

    static func isJunkTitle(_ title: String) -> Bool {
        let t = title.trimmingCharacters(in: .whitespacesAndNewlines)
        if t.count < 3 { return true }
        let lower = t.lowercased()
        if junkTitles.contains(lower) { return true }
        if lower.hasPrefix("visit our other") || lower.hasPrefix("#") { return true }
        if lower.contains("censoreduncensored") || lower.contains("categoriesporn") { return true }
        // 无空格超长串多为导航拼接（英文）；中文标题天然无空格，不适用此规则
        let hasCjk = t.unicodeScalars.contains {
            (0x4E00...0x9FFF).contains($0.value) || (0x3040...0x30FF).contains($0.value)
        }
        if !hasCjk && t.count > 42 && !t.contains(" ") && !t.contains("【") && !t.contains("-") {
            return true
        }
        return false
    }

    static func resolveThumb(_ raw: String?, baseUrl: String) -> String? {
        guard var u = raw?.trimmingCharacters(in: .whitespacesAndNewlines),
              !u.isEmpty, !u.hasPrefix("data:") else { return nil }
        if u.hasPrefix("//") { u = "https:" + u }
        else if u.hasPrefix("/") { u = trimSlash(baseUrl) + u }
        let lower = u.lowercased()
        for bad in ["logo", "icon", "avatar", "no_image", "video-poster",
                    "placeholder", "sprite", "/flags/", "blank.gif"] where lower.contains(bad) {
            return nil
        }
        return HTMLParser.decodeEntities(u)
    }

    /// 从锚点附近 HTML 片段提取封面（data-* 懒加载优先）。
    static func thumbNear(_ fragment: String, baseUrl: String) -> String? {
        for attr in ["data-original", "data-src", "data-lazy-src", "data-webp", "src"] {
            if let value = firstGroup("<img[^>]*\(attr)=\"([^\"]+)\"", in: fragment),
               let thumb = resolveThumb(value, baseUrl: baseUrl) {
                return thumb
            }
        }
        if let value = firstGroup(#"background-image:\s*url\(["']?([^"')]+)"#, in: fragment) {
            return resolveThumb(value, baseUrl: baseUrl)
        }
        return nil
    }

    static func parseMaxPage(_ html: String, config: ExtSiteConfig? = nil) -> Int {
        var maxPage = 1
        for match in regexMatches(#"/page/(\d+)/|[?&](?:page|p)=(\d+)"#, in: html) {
            let g1 = group(match, 1, in: html)
            let value = Int(g1.isEmpty ? group(match, 2, in: html) : g1) ?? 1
            maxPage = max(maxPage, value)
        }
        if config?.siteId == "mjv001_com" {
            let sections = regexMatches("archive-title", in: html).count
            if sections <= 2 {
                for match in regexMatches(#"_(?:list|search)/all/(?:[^/"]+/)?(\d+)\.html"#, in: html) {
                    maxPage = max(maxPage, Int(group(match, 1, in: html)) ?? 1)
                }
            }
        }
        if let value = firstGroup(#"当前\s*\d+\s*/\s*(\d+)\s*页"#, in: html), let n = Int(value) {
            maxPage = max(maxPage, n)
        }
        if let value = firstGroup(#"(?:共|total)\s*(\d+)\s*(?:页|pages)"#, in: html), let n = Int(value) {
            maxPage = max(maxPage, n)
        }
        for match in regexMatches(#"page_go\((\d+)\)"#, in: html) {
            maxPage = max(maxPage, Int(group(match, 1, in: html)) ?? 1)
        }
        for match in regexMatches(#"/page/(\d+)\.html"#, in: html) {
            maxPage = max(maxPage, Int(group(match, 1, in: html)) ?? 1)
        }
        if config?.siteId == "hpjav_com" {
            let total = firstGroup(#"([\d,]{4,})\s*videos"#, in: html)
                .flatMap { Int($0.replacingOccurrences(of: ",", with: "")) }
            maxPage = max(maxPage, total.map { ($0 + 29) / 30 } ?? 1799)
        }
        if config?.siteId == "someav_com" && html.contains("page=") {
            maxPage = max(maxPage, 9999)
        }
        if config?.siteId == "kissjav_li" && html.contains("item-pagination") {
            maxPage = max(maxPage, 9999)
        }
        return maxPage
    }

    /// 通用直连列表：按 linkRegex 扫锚点，在锚点前后窗口内取标题/封面/时长。
    static func parseGenericList(_ html: String, config: ExtSiteConfig) -> (videos: [VideoItem], maxPage: Int) {
        var videos: [VideoItem] = []
        var seen = Set<String>()
        var seenTitles = Set<String>()
        let anchorPattern = "<a[^>]+href=[\"\']?([^\"\'\\s>]+)[\"\']?[^>]*>(.*?)</a>"
        for match in regexMatches(anchorPattern, in: html) {
            let href = HTMLParser.decodeEntities(group(match, 1, in: html))
            let absolute = href.hasPrefix("http") ? href
                : (href.hasPrefix("/") ? trimSlash(config.baseUrl) + href
                   : trimSlash(config.baseUrl) + "/" + href)
            guard let rawId = firstGroup(config.linkRegex, in: absolute),
                  !skipSlugs.contains(rawId.lowercased()), !seen.contains(rawId)
            else { continue }
            // 锚点前后窗口（卡片范围近似）
            let nsRange = match.range
            let start = max(0, nsRange.location - 600)
            let length = min(html.utf16.count - start, nsRange.length + 1200)
            let window = (html as NSString).substring(with: NSRange(location: start, length: length))
            let inner = group(match, 2, in: html)
            var title = firstGroup("<a[^>]+title=\"([^\"]+)\"", in: (html as NSString).substring(with: nsRange)) ?? ""
            if title.isEmpty {
                title = firstGroup("<img[^>]*alt=\"([^\"]+)\"", in: inner) ?? ""
            }
            if title.isEmpty {
                title = firstGroup("<h[1-4][^>]*>(.*?)</h[1-4]>", in: window).map(stripTags) ?? ""
            }
            if title.isEmpty {
                title = stripTags(inner)
            }
            title = HTMLParser.decodeEntities(title).trimmingCharacters(in: .whitespacesAndNewlines)
            if isJunkTitle(title) && (config.siteId == "legsjapan_com" || config.siteId == "cospuri_com") {
                title = rawId.replacingOccurrences(of: "-", with: " ")
            }
            if isJunkTitle(title) { continue }
            let thumb = thumbNear(inner, baseUrl: config.baseUrl)
                ?? thumbNear(window, baseUrl: config.baseUrl)
            let codeLike = firstMatch(#"[A-Za-z]{2,}-?\d{2,}"#, in: title) != nil
            if thumb == nil && !codeLike && title.count < 10 { continue }
            let titleKey = title.lowercased().replacingOccurrences(of: "\\s+", with: "", options: .regularExpression)
            if !seenTitles.insert(titleKey).inserted { continue }
            seen.insert(rawId)
            let duration = firstGroup(#"\b(\d{1,2}:\d{2}(?::\d{2})?)\b"#, in: stripTags(window)) ?? ""
            videos.append(VideoItem(
                id: "\(config.siteId):\(rawId)", title: title, duration: duration,
                coverURL: thumb, siteId: config.siteId))
            if videos.count >= 200 { break }
        }
        return (videos, parseMaxPage(html, config: config))
    }

    /// 运行时从原站导航提取分类（与安卓 extractNavCategories 一致，含未成年暗示标签排除）。
    static func extractNavCategories(_ html: String, config: ExtSiteConfig) -> [ExtCategory] {
        var out: [ExtCategory] = []
        var seen = Set<String>()
        if config.siteId == "wumaobi_com" {
            let blocked = ["幼", "童", "ロリ", "loli", "学生", "少女", "萝莉", "蘿莉",
                           "小柄", "制服", "美少女", "校生", "JD"]
            for match in regexMatches("<a[^>]+href=\"([^\"]*(?:/search/|/series/)[^\"]*)\"[^>]*>(.*?)</a>", in: html) {
                let href = group(match, 1, in: html)
                var name = stripTags(group(match, 2, in: html))
                name = name.replacingOccurrences(of: "^[^\\p{L}\\p{N}]+", with: "", options: .regularExpression)
                let path = href.hasPrefix(config.baseUrl)
                    ? String(href.dropFirst(config.baseUrl.count)) : href
                guard (2...14).contains(name.count),
                      !blocked.contains(where: { name.lowercased().contains($0.lowercased()) }),
                      path.hasPrefix("/search/") || path.hasPrefix("/series/"),
                      seen.insert(path).inserted
                else { continue }
                out.append(ExtCategory(name: name, path: path))
                if out.count >= 40 { break }
            }
            return out
        }
        for match in regexMatches("<a[^>]+href=\"([^\"]+)\"[^>]*>(.*?)</a>", in: html) {
            let href = group(match, 1, in: html)
            let name = stripTags(group(match, 2, in: html))
            guard (2...14).contains(name.count), !isJunkTitle(name) else { continue }
            guard href.hasPrefix(config.baseUrl) || href.hasPrefix("/") else { continue }
            let path = href.hasPrefix(config.baseUrl)
                ? String(href.dropFirst(config.baseUrl.count)) : href
            if path.isEmpty || path == "/" || path.contains("login") || path.contains("register") {
                continue
            }
            if path.contains("search") && !path.contains("query") { continue }
            let catLike = ["categor", "/tag", "/type", "/genre", "/topic", "main_ctg",
                           "/channel", "sort=", "/series", "/actress", "/actors",
                           "/gallery", "/recommend", "/latest", "/hot", "/new"]
                .contains { path.lowercased().contains($0) }
            guard catLike, seen.insert(path).inserted else { continue }
            out.append(ExtCategory(name: name, path: path))
            if out.count >= 24 { break }
        }
        return out
    }
}

// MARK: - 特殊站列表（aplovesoon / hohoj / HelloAVGirls）

extension ExtAPI {
    static func formatDuration(_ seconds: Int) -> String {
        if seconds <= 0 { return "" }
        let h = seconds / 3600, m = (seconds % 3600) / 60, s = seconds % 60
        return h > 0 ? String(format: "%d:%02d:%02d", h, m, s)
                     : String(format: "%d:%02d", m, s)
    }

    /// aplovesoon：Nuxt devalue payload 扫描含 id/title/coverUrl 的对象。
    static func parseAplovesoonList(_ html: String, siteId: String) -> (videos: [VideoItem], maxPage: Int) {
        var videos: [VideoItem] = []
        var seen = Set<String>()
        if let payload = firstGroup(#"id="__NUXT_DATA__"[^>]*>(.*?)</script>"#, in: html),
           let data = payload.data(using: .utf8),
           let array = (try? JSONSerialization.jsonObject(with: data)) as? [Any] {
            func resolve(_ index: Int, _ depth: Int) -> Any? {
                guard depth <= 6, index >= 0, index < array.count else { return nil }
                switch array[index] {
                case let dict as [String: Any]:
                    var map: [String: Any] = [:]
                    for (key, value) in dict {
                        if let ref = value as? Int {
                            map[key] = resolve(ref, depth + 1)
                        } else {
                            map[key] = value
                        }
                    }
                    return map
                case let list as [Any]:
                    if let first = list.first as? String, !first.isEmpty {
                        if list.count > 1, let ref = list[1] as? Int {
                            return resolve(ref, depth + 1)
                        }
                        return nil
                    }
                    return list.map { value -> Any in
                        if let ref = value as? Int { return resolve(ref, depth + 1) ?? value }
                        return value
                    }
                default:
                    return array[index]
                }
            }
            for index in array.indices {
                guard let obj = array[index] as? [String: Any],
                      obj["coverUrl"] != nil, obj["title"] != nil, obj["id"] != nil,
                      let resolved = resolve(index, 0) as? [String: Any],
                      let idNumber = resolved["id"] as? NSNumber,
                      let title = resolved["title"] as? String, !title.isEmpty
                else { continue }
                let id = "\(idNumber.int64Value)"
                guard seen.insert(id).inserted else { continue }
                let code = resolved["code"] as? String ?? ""
                let durationSec = (resolved["durationSeconds"] as? NSNumber)?.intValue ?? 0
                var cover = resolved["coverUrl"] as? String
                if let c = cover, c.isEmpty || c.contains("xnmedias") || c.contains("aifuliji") {
                    cover = nil
                }
                videos.append(VideoItem(
                    id: "\(siteId):\(id)",
                    title: code.isEmpty ? title : "\(code) \(title)",
                    duration: formatDuration(durationSec),
                    coverURL: cover, siteId: siteId))
                if videos.count >= 60 { break }
            }
        }
        if videos.isEmpty {
            for match in regexMatches("<a[^>]+href=\"/videos/(\\d+)\"[^>]*>(.*?)</a>", in: html) {
                let id = group(match, 1, in: html)
                guard seen.insert(id).inserted else { continue }
                let inner = group(match, 2, in: html)
                let title = firstGroup("<img[^>]*alt=\"([^\"]+)\"", in: inner) ?? stripTags(inner)
                guard !title.isEmpty else { continue }
                videos.append(VideoItem(
                    id: "\(siteId):\(id)", title: HTMLParser.decodeEntities(title),
                    coverURL: thumbNear(inner, baseUrl: "https://aplovesoon.com"),
                    siteId: siteId))
            }
        }
        var maxPage = 1
        for match in regexMatches(#"[?&]page=(\d+)"#, in: html) {
            maxPage = max(maxPage, Int(group(match, 1, in: html)) ?? 1)
        }
        return (videos, maxPage)
    }

    static func parseHohojList(_ html: String, siteId: String) -> (videos: [VideoItem], maxPage: Int) {
        var videos: [VideoItem] = []
        var seen = Set<String>()
        for match in regexMatches("<a[^>]+href=\"[^\"]*/video\\?id=(\\d+)\"[^>]*>(.*?)</a>", in: html) {
            let id = group(match, 1, in: html)
            guard seen.insert(id).inserted else { continue }
            let inner = group(match, 2, in: html)
            let nsRange = match.range
            let start = max(0, nsRange.location - 400)
            let length = min(html.utf16.count - start, nsRange.length + 800)
            let window = (html as NSString).substring(with: NSRange(location: start, length: length))
            var title = firstGroup("video-item-title\"[^>]*>(.*?)<", in: window).map(stripTags) ?? ""
            if title.isEmpty {
                title = firstGroup("<img[^>]*alt=\"([^\"]+)\"", in: inner) ?? stripTags(inner)
            }
            guard title.count >= 3 else { continue }
            videos.append(VideoItem(
                id: "\(siteId):\(id)", title: HTMLParser.decodeEntities(title),
                coverURL: thumbNear(window, baseUrl: "https://hohoj.tv"), siteId: siteId))
            if videos.count >= 40 { break }
        }
        var maxPage = 1
        for match in regexMatches(#"(?:changePage\((\d+)\)|[?&]p=(\d+))"#, in: html) {
            let g1 = group(match, 1, in: html)
            maxPage = max(maxPage, Int(g1.isEmpty ? group(match, 2, in: html) : g1) ?? 1)
        }
        return (videos, maxPage)
    }

    /// HelloAVGirls 官方 API。
    static func parseHelloAvList(url: String, config: ExtSiteConfig) async -> (videos: [VideoItem], maxPage: Int)? {
        guard let json = await fetch(url),
              let data = json.data(using: .utf8),
              let array = (try? JSONSerialization.jsonObject(with: data)) as? [[String: Any]]
        else { return nil }
        var videos: [VideoItem] = []
        for obj in array {
            guard let id = (obj["id"] as? NSNumber)?.intValue, id > 0 else { continue }
            let cover = obj["cover"] as? String
            videos.append(VideoItem(
                id: "\(config.siteId):\(id)",
                title: (obj["title"] as? String).flatMap { $0.isEmpty ? nil : $0 } ?? "视频 \(id)",
                coverURL: (cover?.isEmpty == false) ? cover : nil,
                siteId: config.siteId))
        }
        var countUrl = url.replacingOccurrences(of: "/api/content?", with: "/api/content/count?")
        countUrl = countUrl.replacingOccurrences(
            of: #"&?(limit|offset|sort_by|order_by|with_images)=[^&]*"#,
            with: "", options: .regularExpression)
        var total = videos.count
        if let countJson = await fetch(countUrl),
           let countData = countJson.data(using: .utf8),
           let obj = (try? JSONSerialization.jsonObject(with: countData)) as? [String: Any],
           let value = (obj["total"] as? NSNumber)?.intValue {
            total = value
        }
        return (videos, max(1, (total + 29) / 30))
    }
}

// MARK: - 播放流解析（预览过滤 / embed / 多源，与安卓一致）

extension ExtAPI {
    /// 广告/预览流判定：MJV 相关推荐悬停预览（9smv/CH/HH thumb）等一律过滤。
    static func isPreviewOrAdStream(_ url: String) -> Bool {
        let u = url.lowercased()
        if ["preview", "9smv", "thumb", ".t.mp4", "320x240", "/assets/",
            "bigbuckbunny", "gifb.", "imgstream"].contains(where: { u.contains($0) }) {
            return true
        }
        return firstMatch(#"/(?:ch|hh)\d+\.mp4"#, in: u) != nil
    }

    static func findStreamIn(_ text: String) -> String? {
        let t = text.replacingOccurrences(of: "\\/", with: "/")
        if let m3u8 = firstGroup(#"(https?://[^"'\\ ]+\.m3u8[^"'\\ ]*)"#, in: t) {
            return m3u8
        }
        // KissJAV 等 KVS 站：video_url 为 base64 的 get_file mp4 地址
        for match in regexMatches(#"video_url(?:_hd)?\s*:\s*'([A-Za-z0-9+/=]{20,})'"#, in: t) {
            let b64 = group(match, 1, in: t)
            if let data = Data(base64Encoded: b64),
               let decoded = String(data: data, encoding: .utf8),
               decoded.hasPrefix("http"),
               decoded.contains(".mp4") || decoded.contains("get_file") {
                return decoded
            }
        }
        for match in regexMatches(#"(https?://[^"'\\ ]+\.mp4[^"'\\ ]*)"#, in: t) {
            let value = group(match, 1, in: t)
            if !isPreviewOrAdStream(value) { return value }
        }
        return nil
    }

    /// AES-CBC 解密（CommonCrypto）。padding 为 PKCS7 或 NoPadding。
    static func aesDecrypt(base64: String, key: String, iv: String, pkcs7: Bool) -> String? {
        guard let data = Data(base64Encoded: base64) else { return nil }
        let keyBytes = Array(key.utf8)
        let ivBytes = Array(iv.utf8)
        guard [16, 24, 32].contains(keyBytes.count), ivBytes.count == 16 else { return nil }
        var outLength = 0
        var out = [UInt8](repeating: 0, count: data.count + kCCBlockSizeAES128)
        let status = data.withUnsafeBytes { dataPtr in
            CCCrypt(CCOperation(kCCDecrypt), CCAlgorithm(kCCAlgorithmAES),
                    CCOptions(pkcs7 ? kCCOptionPKCS7Padding : 0),
                    keyBytes, keyBytes.count, ivBytes,
                    dataPtr.baseAddress, data.count,
                    &out, out.count, &outLength)
        }
        guard status == kCCSuccess else { return nil }
        return String(bytes: out.prefix(outLength), encoding: .utf8)
    }

    /// MJV 原站 SERVER 源：vfcz_1080p（mvarr['10_1']）/ vfcz_720p（mvarr['11_1']）。
    static func parseMjvSources(_ html: String) -> [StreamSource] {
        func jsVar(_ name: String) -> String? {
            firstGroup("\(name)\\s*=\\s*'?([^';]+)'?;", in: html)?
                .trimmingCharacters(in: .whitespaces)
        }
        guard let key = jsVar("argdeqweqweqwe"), let iv = jsVar("hdddedg252"),
              let base = jsVar("hcdeedg252").flatMap({ Int($0) }),
              let xor = jsVar("hadeedg252").flatMap({ Int($0) }),
              let sepScalar = UnicodeScalar(base + 97)
        else { return [] }
        let sep = String(Character(sepScalar))
        var sources: [StreamSource] = []
        for (tag, name) in [("10_1", "vfcz_1080p"), ("11_1", "vfcz_720p")] {
            guard let block = firstGroup("mvarr\\[['\"]\(tag)['\"]\\]\\s*=\\s*(\\[.*?]);", in: html)
            else { continue }
            let entryPattern = #"\[\s*'([^']*)'\s*,\s*'([^']*)'\s*,\s*'[^']*'\s*,\s*'([^']*)'\s*,\s*'([^']*)'"#
            for match in regexMatches(entryPattern, in: block) {
                let enc = group(match, 2, in: block)
                if enc.isEmpty { continue }
                var b64 = ""
                for part in enc.components(separatedBy: sep) {
                    guard let value = Int(part, radix: base),
                          let scalar = UnicodeScalar(value ^ xor) else { continue }
                    b64.append(Character(scalar))
                }
                guard let plain = aesDecrypt(base64: b64, key: key, iv: iv, pkcs7: true),
                      plain.count >= 16,
                      plain.allSatisfy({ $0.isLetter || $0.isNumber || "+/=_-".contains($0) })
                else { continue }
                var url = group(match, 3, in: block) + plain + group(match, 4, in: block)
                if url.hasPrefix("//") { url = "https:" + url }
                if url.hasPrefix("http") && !isPreviewOrAdStream(url) {
                    sources.append(StreamSource(name: name, embedUrl: url))
                    break
                }
            }
        }
        return sources
    }

    /// Dean Edwards packer 解包。
    static func unpackPacker(_ html: String) -> String? {
        guard let start = firstMatch(#"eval\(function\(p,a,c,k,e,[rd]\)\{.*?\}\('"#, in: html)
        else { return nil }
        let ns = html as NSString
        var j = start.range.location + start.range.length
        var packed = ""
        while j < ns.length {
            let char = ns.substring(with: NSRange(location: j, length: 1))
            if char == "\\" && j + 1 < ns.length {
                packed += ns.substring(with: NSRange(location: j, length: 2))
                j += 2
                continue
            }
            if char == "'" { break }
            packed += char
            j += 1
        }
        packed = packed.replacingOccurrences(of: "\\'", with: "'")
            .replacingOccurrences(of: "\\\\", with: "\\")
        let rest = ns.substring(from: j)
        guard let head = firstMatch(#"^',(\d+),(\d+),'"#, in: rest),
              let radix = Int(group(head, 1, in: rest)),
              let count = Int(group(head, 2, in: rest))
        else { return nil }
        let kwStart = head.range.location + head.range.length
        let restNs = rest as NSString
        let kwEnd = restNs.range(of: "'.split('|')").location
        guard kwEnd != NSNotFound, kwEnd > kwStart else { return nil }
        let keywords = restNs.substring(
            with: NSRange(location: kwStart, length: kwEnd - kwStart)).components(separatedBy: "|")
        func enc(_ n: Int) -> String {
            let digits = Array("0123456789abcdefghijklmnopqrstuvwxyz")
            if n < radix {
                return n < 36 ? String(digits[n]) : String(Character(UnicodeScalar(n + 29)!))
            }
            return enc(n / radix) + enc(n % radix)
        }
        var dict: [String: String] = [:]
        for i in 0..<count where i < keywords.count && !keywords[i].isEmpty {
            dict[enc(i)] = keywords[i]
        }
        var result = ""
        var lastEnd = packed.startIndex
        for match in regexMatches(#"\b\w+\b"#, in: packed) {
            guard let range = Range(match.range, in: packed) else { continue }
            result += packed[lastEnd..<range.lowerBound]
            let word = String(packed[range])
            result += dict[word] ?? word
            lastEnd = range.upperBound
        }
        result += packed[lastEnd...]
        return result
    }

    /// 解析 embed 页播放流，返回 (stream, referer)。
    static func resolveEmbedStream(embedUrl: String, referer: String) async -> (String, String)? {
        var url = embedUrl
        guard var html = await fetch(url, referer: referer) else { return nil }
        // JavGuru searcho 网关
        if html.contains("window.cfg") && html.contains("activate_real_stream") {
            let cid = firstGroup(#"cid:\s*'([^']+)'"#, in: html)
            let base = firstGroup(#"base:\s*'([^']+)'"#, in: html)
            let rtype = firstGroup(#"rtype:\s*'([^']+)'"#, in: html)
            let keys = firstGroup(#"keys:\s*\[(.*?)]"#, in: html).map { segment in
                regexMatches(#"'(data-[^']+)'"#, in: segment).map { group($0, 1, in: segment) }
            } ?? []
            if let cid = cid, let base = base, let rtype = rtype, !keys.isEmpty {
                let div = firstGroup("id=\"\(cid)\"[^>]*>", in: html, 0) ?? ""
                let token = keys.map { firstGroup("\($0)=\"([^\"]+)\"", in: div) ?? "" }.joined()
                if !token.isEmpty {
                    url = base + "?" + rtype + "r=" + String(token.reversed())
                    guard let next = await fetch(url, referer: embedUrl) else { return nil }
                    html = next
                }
            }
        }
        if let stream = findStreamIn(html) { return (stream, url) }
        // JAV777 player777G：ajax get3G.php 移位混淆 JS（每字符 -5 后 URL 解码）
        if let ajaxPath = firstGroup(#"ajax\.open\s*\(\s*"GET",\s*"([^"]*get3G\.php[^"]*)""#, in: html) {
            let ajaxUrl = ajaxPath.hasPrefix("http") ? ajaxPath
                : url.components(separatedBy: "/").dropLast().joined(separator: "/") + "/" + ajaxPath
            if let resp = await fetch(ajaxUrl, referer: url),
               let enc = firstGroup(#"ccsJsCmds = '([^']+)'"#, in: resp) {
                let shifted = String(enc.unicodeScalars.compactMap {
                    UnicodeScalar($0.value &- 5).map { Character($0) }
                })
                if let decoded = shifted.removingPercentEncoding,
                   let stream = findStreamIn(decoded) {
                    return (stream, url)
                }
            }
        }
        // Streamtape
        if let link = firstGroup(#"(//streamtape\.com/get_video\?[^"< ]+)"#, in: html) {
            return ("https:" + link, url)
        }
        if let unpacked = unpackPacker(html), let stream = findStreamIn(unpacked) {
            return (stream, url)
        }
        // Vidara
        if url.contains("vidara"),
           let filecode = firstGroup(#"/e/([A-Za-z0-9]+)"#, in: url),
           let text = await postJSON(
               "https://vidara.to/api/stream",
               body: "{\"filecode\":\"\(filecode)\",\"device\":\"mobile\",\"codecs\":[]}",
               referer: url),
           let stream = firstGroup(#""streaming_url"\s*:\s*"([^"]+)""#, in: text) {
            return (stream.replacingOccurrences(of: "\\/", with: "/"), url)
        }
        // Cossora（CosplayTele）：videoURL 为 AES-256-CBC 加密 m3u8
        if let enc = firstGroup(#"const videoURL = '([^']+)'"#, in: html),
           let key = firstGroup(#"decryptLink\(videoURL, '([^']+)'\)"#, in: html),
           key.count >= 32,
           let plain = aesDecrypt(base64: enc, key: key,
                                  iv: String(key.prefix(16)), pkcs7: false),
           let stream = findStreamIn(plain) {
            return (stream, url)
        }
        // iframe 一层跟随
        for match in regexMatches("<iframe[^>]+src=\"([^\"]+)\"", in: html) {
            var src = HTMLParser.decodeEntities(group(match, 1, in: html))
            if src.hasPrefix("//") { src = "https:" + src }
            else if src.hasPrefix("/") {
                if let host = URL(string: url)?.host { src = "https://\(host)\(src)" }
            }
            guard src.hasPrefix("http"), !src.lowercased().contains("ads"),
                  !src.lowercased().contains("googletagmanager"), src != "about:blank",
                  src != url
            else { continue }
            if let inner = await fetch(src, referer: url) {
                if let stream = findStreamIn(inner) { return (stream, src) }
                if let unpacked = unpackPacker(inner), let stream = findStreamIn(unpacked) {
                    return (stream, src)
                }
            }
            break
        }
        return nil
    }

    /// JavGuru 全部 STREAM 源。
    static func parseGuruSources(_ html: String) -> [StreamSource] {
        var out: [StreamSource] = []
        for match in regexMatches("<a[^>]*data-localize=\"([^\"]+)\"[^>]*>(.*?)</a>", in: html) {
            let token = group(match, 1, in: html)
            let name = stripTags(group(match, 2, in: html))
            guard !name.isEmpty, !token.isEmpty,
                  let b64 = firstGroup("var \(token) = \\{.*?\"iframe_url\":\"([^\"]+)\"", in: html),
                  let data = Data(base64Encoded: b64),
                  let url = String(data: data, encoding: .utf8),
                  url.hasPrefix("http"), !out.contains(where: { $0.embedUrl == url })
            else { continue }
            out.append(StreamSource(name: name, embedUrl: url))
        }
        return out
    }

    /// 91Porna 原站播放 API。
    static func fetch91Stream(detailUrl: String) async -> String? {
        guard let id = firstGroup(#"video_key=([A-Za-z0-9]+)"#, in: detailUrl),
              let text = await postJSON(
                  "https://91porna.com/api/videos/\(id)/playback",
                  body: "{}", referer: detailUrl)
        else { return nil }
        return firstGroup(#""main"\s*:\s*"([^"]+\.m3u8[^"]*)""#, in: text)?
            .replacingOccurrences(of: "\\u0026", with: "&")
            .replacingOccurrences(of: "\\/", with: "/")
    }

    static func extractLinks(_ html: String) -> [MagnetItem] {
        var links: [MagnetItem] = []
        var seen = Set<String>()
        for match in regexMatches("<a[^>]+href=\"([^\"]+)\"[^>]*>(.*?)</a>", in: html) {
            let href = HTMLParser.decodeEntities(group(match, 1, in: html))
            let text = stripTags(group(match, 2, in: html))
            let isMagnet = href.hasPrefix("magnet:")
            let lower = text.lowercased()
            let isDownload = lower.contains("download") || text.contains("下载")
                || text.contains("下載") || lower == "k2s"
                || lower.contains("rapidgator") || href.lowercased().contains("keep2share")
                || href.lowercased().contains("rapidgator")
            guard (isMagnet || isDownload), seen.insert(href).inserted, links.count < 50
            else { continue }
            links.append(MagnetItem(
                name: text.isEmpty ? String(href.prefix(60)) : text,
                uri: href, meta: isMagnet ? "磁力链接" : "下载链接"))
        }
        return links
    }
}

// MARK: - 详情解析

extension ExtAPI {
    static func ogMeta(_ html: String, _ property: String) -> String? {
        firstGroup("property=\"\(property)\" content=\"([^\"]+)\"", in: html)
            .map { HTMLParser.decodeEntities($0) }
    }

    static func iframeSources(_ html: String, baseUrl: String) -> [String] {
        var out: [String] = []
        for match in regexMatches("<iframe[^>]+src=\"([^\"]+)\"", in: html) {
            var src = HTMLParser.decodeEntities(group(match, 1, in: html))
            if src.hasPrefix("//") { src = "https:" + src }
            else if src.hasPrefix("/") { src = trimSlash(baseUrl) + src }
            guard src.hasPrefix("http"), !src.lowercased().contains("ads"),
                  !src.lowercased().contains("googletagmanager"),
                  !out.contains(src)
            else { continue }
            out.append(src)
        }
        return out
    }

    /// 原网站播放源地址：详情页 iframe embed、data-embed/data-src/data-link、
    /// play.php/player*.php 等原站播放器地址，全部进多源列表可切换。
    /// 视频流加载不了时用户可切原站源（解析后仍走 AVPlayer 原生播放）。
    static func originalSources(_ html: String, baseUrl: String) -> [StreamSource] {
        var urls: [String] = []
        func add(_ raw: String) {
            var src = HTMLParser.decodeEntities(raw)
                .replacingOccurrences(of: "\\/", with: "/")
                .trimmingCharacters(in: .whitespaces)
            if src.hasPrefix("//") { src = "https:" + src }
            else if src.hasPrefix("/") { src = trimSlash(baseUrl) + src }
            let lower = src.lowercased()
            guard src.hasPrefix("http"), !lower.contains("ads"),
                  !lower.contains("googletagmanager"), !lower.contains("doubleclick"),
                  !lower.hasSuffix(".js"), !lower.hasSuffix(".css"),
                  !urls.contains(src)
            else { return }
            urls.append(src)
        }
        for src in iframeSources(html, baseUrl: baseUrl) { add(src) }
        for match in regexMatches(
            #"(?:data-embed|data-src|data-link|data-url|data-video)\s*=\s*"([^"]+)""#, in: html) {
            let value = group(match, 1, in: html)
            let lower = value.lowercased()
            if lower.contains("embed") || lower.contains("player")
                || lower.contains("play.php") || lower.contains("/e/")
                || lower.contains("video") {
                add(value)
            }
        }
        for match in regexMatches(
            #"(https?:)?//[^"'\s<>]*(?:play\.php|player[0-9A-Za-z]*\.php|/embed/|/e/)[^"'\s<>]*"#,
            in: html.replacingOccurrences(of: "\\/", with: "/")) {
            add(group(match, 0, in: html.replacingOccurrences(of: "\\/", with: "/")))
        }
        return urls.prefix(10).enumerated().map {
            StreamSource(name: $0.offset == 0 ? "原站播放源" : "原站源\($0.offset + 1)",
                         embedUrl: $0.element)
        }
    }

    /// 合并多源：站点专用源在前，原站源补齐，去重。
    static func mergeSources(_ primary: [StreamSource],
                             _ extra: [StreamSource]) -> [StreamSource] {
        var out = primary
        for source in extra where !out.contains(where: { $0.embedUrl == source.embedUrl }) {
            out.append(source)
        }
        return out
    }

    static func parseGenericDetail(html: String, fallback: VideoItem,
                                   config: ExtSiteConfig, detailUrl: String) async -> ExtDetail {
        let title = firstGroup("<h1[^>]*>(.*?)</h1>", in: html).map(stripTags)
            .flatMap { $0.isEmpty ? nil : $0 }
            ?? ogMeta(html, "og:title") ?? fallback.title
        let cover = ogMeta(html, "og:image")
            ?? firstGroup(#"pic\s*:\s*['"](https?:[^'"]+)['"]"#,
                          in: html.replacingOccurrences(of: "\\/", with: "/"))
            ?? fallback.coverURL
        var stream: String?
        switch config.siteId {
        case "mjv001_com", "jav777_xyz":
            stream = nil
        case "91porna_com":
            stream = await fetch91Stream(detailUrl: detailUrl)
        default:
            stream = findStreamIn(html)
        }
        var streamReferer = detailUrl
        if stream == nil, config.siteId != "mjv001_com", config.siteId != "jav777_xyz",
           let iframe = iframeSources(html, baseUrl: config.baseUrl).first,
           let embedHtml = await fetch(iframe, referer: detailUrl) {
            stream = findStreamIn(embedHtml)
            if stream != nil { streamReferer = iframe }
        }
        var genres: [String] = []
        for match in regexMatches(
            "<a[^>]+href=\"[^\"]*(?:/category/|/tag/|/genre|_category/)[^\"]*\"[^>]*>(.*?)</a>",
            in: html) {
            let name = stripTags(group(match, 1, in: html))
            if !name.isEmpty, name.count <= 16, !genres.contains(name) {
                genres.append(name)
            }
            if genres.count >= 10 { break }
        }
        var sources: [StreamSource]
        switch config.siteId {
        case "mjv001_com":
            sources = parseMjvSources(html)
        case "jav777_xyz":
            sources = iframeSources(html, baseUrl: config.baseUrl)
                .filter { $0.contains("player777") || $0.contains("520cc") }
                .map { StreamSource(name: "原站播放源", embedUrl: $0) }
        case "jav_guru":
            sources = parseGuruSources(html)
        case "coser_tv":
            var list: [StreamSource] = []
            for match in regexMatches(
                #""provider"\s*:\s*"([^"]+)"\s*,\s*"embed"\s*:\s*"([^"]+)""#, in: html) {
                let embed = group(match, 2, in: html).replacingOccurrences(of: "\\/", with: "/")
                if !list.contains(where: { $0.embedUrl == embed }) {
                    list.append(StreamSource(name: group(match, 1, in: html), embedUrl: embed))
                }
            }
            sources = list
        case "cosplaytele_com", "dfjav_com", "69vj_com":
            sources = iframeSources(html, baseUrl: config.baseUrl).enumerated().map {
                StreamSource(name: "播放源\($0.offset + 1)", embedUrl: $0.element)
            }
        default:
            sources = []
        }
        // 所有站多源列表都包含原网站播放源地址（embed/play.php 等）。
        sources = mergeSources(sources, originalSources(html, baseUrl: config.baseUrl))
        var images: [String] = []
        if config.siteId == "cosplaytele_com" {
            for match in regexMatches("<img[^>]+(?:data-src|data-lazy-src|src)=\"([^\"]+)\"", in: html) {
                var u = HTMLParser.decodeEntities(group(match, 1, in: html))
                if u.hasPrefix("//") { u = "https:" + u }
                guard u.contains("/wp-content/uploads/") else { continue }
                u = u.replacingOccurrences(
                    of: #"-\d+x\d+(\.(?:jpg|jpeg|png|webp))"#,
                    with: "$1", options: .regularExpression)
                if !images.contains(u) { images.append(u) }
                if images.count >= 120 { break }
            }
        }
        return ExtDetail(
            title: title, cover: cover, stream: stream, streamReferer: streamReferer,
            infoText: firstGroup("name=\"description\" content=\"([^\"]+)\"", in: html) ?? "",
            genres: genres, magnets: extractLinks(html), sources: sources, images: images)
    }

    static func parseAplovesoonDetail(html: String, fallback: VideoItem) -> ExtDetail {
        var stream = firstGroup(#""contentUrl"\s*:\s*"([^"]+\.m3u8[^"]*)"#, in: html)?
            .replacingOccurrences(of: "\\/", with: "/")
        if let s = stream, s.hasPrefix("/") { stream = "https://aplovesoon.com" + s }
        if stream == nil { stream = findStreamIn(html) }
        let title = ogMeta(html, "og:title")?
            .components(separatedBy: "｜").first ?? fallback.title
        var cover = ogMeta(html, "og:image")
        if let c = cover, c.contains("og-share") { cover = nil }
        return ExtDetail(
            title: title, cover: cover ?? fallback.coverURL, stream: stream,
            sources: originalSources(html, baseUrl: "https://aplovesoon.com"))
    }

    static func parseHohojDetail(html: String, fallback: VideoItem, baseUrl: String) async -> ExtDetail {
        let title = firstGroup("hh-watch__title\"[^>]*>(.*?)</h1>", in: html).map(stripTags)
            .flatMap { $0.isEmpty ? nil : $0 } ?? fallback.title
        let cover = firstGroup("<img hidden[^>]*src=\"([^\"]+)\"", in: html) ?? fallback.coverURL
        var stream: String?
        if let embed = firstGroup("<iframe[^>]*class=\"[^\"]*player[^\"]*\"[^>]*src=\"([^\"]+)\"", in: html)
            ?? iframeSources(html, baseUrl: baseUrl).first {
            let embedUrl = embed.hasPrefix("http") ? embed : baseUrl + embed
            if let embedHtml = await fetch(embedUrl, referer: baseUrl + "/") {
                stream = findStreamIn(embedHtml)
            }
        }
        var genres: [String] = []
        for match in regexMatches("<a[^>]+href=\"[^\"]*/main_ctg[^\"]*\"[^>]*>(.*?)</a>", in: html) {
            let name = stripTags(group(match, 1, in: html))
            if !name.isEmpty, name.count <= 12, !genres.contains(name) { genres.append(name) }
            if genres.count >= 10 { break }
        }
        return ExtDetail(
            title: title, cover: cover, stream: stream, genres: genres,
            sources: originalSources(html, baseUrl: baseUrl))
    }

    /// HelloAVGirls 详情 API 取 hls（与安卓一致：/api/content/{id}）。
    static func fetchHelloAvDetail(config: ExtSiteConfig, rawId: String,
                                   fallback: VideoItem) async -> ExtDetail? {
        guard let json = await fetch("\(config.baseUrl)/api/content/\(rawId)"),
              let data = json.data(using: .utf8),
              let obj = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any]
        else { return nil }
        let stream = (obj["hls"] as? String) ?? (obj["video"] as? String)
            ?? (obj["url"] as? String) ?? findStreamIn(json)
        return ExtDetail(
            title: (obj["title"] as? String) ?? fallback.title,
            cover: (obj["cover"] as? String) ?? fallback.coverURL,
            stream: stream)
    }

    /// 跨源自动播放：无流时按番号到 123AV/aplovesoon/hohoj 搜索匹配完整版。
    static func crossSourceStream(code: String, excludeSiteId: String) async -> (String, String, String)? {
        let norm = code.lowercased()
            .replacingOccurrences(of: "-", with: "")
            .replacingOccurrences(of: "_", with: "")
        func matches(_ title: String) -> Bool {
            title.lowercased()
                .replacingOccurrences(of: "-", with: "")
                .replacingOccurrences(of: "_", with: "")
                .replacingOccurrences(of: " ", with: "")
                .contains(norm)
        }
        if excludeSiteId != "123av_com" {
            let enc = encodeQuery(code)
            if let html = await fetch("https://123av.com/cn/search?keyword=\(enc)") {
                let page = HTMLParser.parseVideoList(html)
                for item in page.videos where matches(item.title) {
                    guard let detailHtml = await fetch("https://123av.com/cn/v/\(item.id)"),
                          let embed = firstGroup(
                              #"(https?://[^"'\\ ]+/e/[A-Za-z0-9]+[^"'\\ ]*)"#,
                              in: detailHtml.replacingOccurrences(of: "\\/", with: "/")),
                          let origin = firstGroup(#"(https?://[^/]+)"#, in: embed),
                          let hash = firstGroup(#"/e/([A-Za-z0-9]+)"#, in: embed),
                          let streamJson = await fetch("\(origin)/stream?id=\(hash)", referer: embed),
                          let stream = firstGroup(#""stream"\s*:\s*"([^"]+)""#, in: streamJson)
                    else { continue }
                    return ("123AV", stream.replacingOccurrences(of: "\\/", with: "/"), embed)
                }
            }
        }
        for siteId in ["aplovesoon_com", "hohoj_tv"] where siteId != excludeSiteId {
            let config = SiteCatalog.config(for: siteId)
            let url = listUrl(config, category: config.categories[0], keyword: code, page: 1)
            guard let html = await fetch(url) else { continue }
            let list = config.kind == .aplovesoon
                ? parseAplovesoonList(html, siteId: siteId).videos
                : parseHohojList(html, siteId: siteId).videos
            guard let hit = list.first(where: { matches($0.title) }) else { continue }
            let detailUrl = config.kind == .aplovesoon
                ? "\(config.baseUrl)/videos/\(hit.rawId)/"
                : "\(config.baseUrl)/video?id=\(hit.rawId)"
            guard let detailHtml = await fetch(detailUrl) else { continue }
            let detail: ExtDetail
            if config.kind == .aplovesoon {
                detail = parseAplovesoonDetail(html: detailHtml, fallback: hit)
            } else {
                detail = await parseHohojDetail(html: detailHtml, fallback: hit, baseUrl: config.baseUrl)
            }
            if let stream = detail.stream, !stream.isEmpty {
                return (config.displayName, stream, detailUrl)
            }
        }
        return nil
    }

    static func extractCode(_ title: String) -> String? {
        firstGroup(#"\b([A-Za-z]{2,6}-?\d{2,5})\b"#, in: title)
            ?? firstGroup(#"\b(FC2-?PPV-?\d+)\b"#, in: title)
    }
}
