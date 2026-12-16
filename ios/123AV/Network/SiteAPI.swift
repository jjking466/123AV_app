import Foundation

enum SiteError: LocalizedError {
    case http(Int)
    case emptyResponse
    case streamUnavailable

    var errorDescription: String? {
        switch self {
        case .http(let code):
            return "服务器返回 \(code)，请稍后重试"
        case .emptyResponse:
            return "没有获取到数据，请检查网络后重试"
        case .streamUnavailable:
            return "暂时无法获取播放地址，请稍后重试"
        }
    }
}

/// 站点网络层：URLSession + 移动端 UA，与 Android 版协议一致。
struct SiteAPI {
    static let shared = SiteAPI()

    static let baseURL = "https://123av.com"
    /// iPhone Safari UA，与真机 Safari 测试一致。
    static let userAgent = ExtAPI.ua

    private var session: URLSession { NetSession.shared }

    private init() {}

    /// 归一化中文路径：接受 "new"、"/cn/new"、完整 URL 等形式，统一为
    /// https://123av.com/cn/{path}，避免 /cn/cn/ 重复拼接。
    func cnURL(_ path: String) -> URL {
        var clean = path.trimmingCharacters(in: .whitespacesAndNewlines)
        if clean.hasPrefix(Self.baseURL) {
            clean = String(clean.dropFirst(Self.baseURL.count))
        }
        while clean.hasPrefix("/") { clean = String(clean.dropFirst()) }
        for prefix in ["cn/", "zh/", "tw/"] where clean.hasPrefix(prefix) {
            clean = String(clean.dropFirst(prefix.count))
            break
        }
        let urlString = clean.isEmpty
            ? "\(Self.baseURL)/cn"
            : "\(Self.baseURL)/cn/\(clean)"
        // href 中可能含空格等字符，做最小编码（保留已编码的 % 与查询串符号）。
        let encoded = urlString.replacingOccurrences(of: " ", with: "%20")
        return URL(string: encoded) ?? URL(string: "\(Self.baseURL)/cn")!
    }

    private func makeRequest(_ url: URL, referer: String? = nil,
                             timeout: TimeInterval? = nil) -> URLRequest {
        var request = URLRequest(url: url)
        if let timeout = timeout { request.timeoutInterval = timeout }
        ExtAPI.applySafariHeaders(&request)
        request.setValue(referer ?? "\(Self.baseURL)/", forHTTPHeaderField: "Referer")
        return request
    }

    func fetchHTML(_ url: URL, timeout: TimeInterval? = nil) async throws -> String {
        let start = Date()
        do {
            let (data, response) = try await session.data(
                for: makeRequest(url, timeout: timeout))
            let ms = Int(Date().timeIntervalSince(start) * 1000)
            if let http = response as? HTTPURLResponse, !(200..<300).contains(http.statusCode) {
                AppLog.warn("123AV", "\(url.absoluteString) HTTP \(http.statusCode) \(ms)ms")
                throw SiteError.http(http.statusCode)
            }
            guard let html = ExtAPI.decodeHTML(data) else {
                AppLog.error("123AV", "\(url.absoluteString) 内容解码失败 \(data.count)字节")
                throw SiteError.emptyResponse
            }
            AppLog.debug("123AV", "\(url.absoluteString) \(data.count)字节 \(ms)ms")
            return html
        } catch let error as SiteError {
            throw error
        } catch {
            AppLog.error("123AV", url.absoluteString, error)
            throw error
        }
    }

    /// 列表页完整 URL（直连与 WebView 回退共用）。
    func listURL(path: String, page: Int) -> URL {
        var urlString = cnURL(path).absoluteString
        if page > 1 {
            urlString += (urlString.contains("?") ? "&" : "?") + "page=\(page)"
        }
        return URL(string: urlString) ?? cnURL(path)
    }

    /// 抓取一页视频列表。path 为栏目/分类路径，page 从 1 开始。
    func fetchList(path: String, page: Int,
                   timeout: TimeInterval? = nil) async throws -> ListPage {
        let html = try await fetchHTML(listURL(path: path, page: page),
                                       timeout: timeout)
        return HTMLParser.parseVideoList(html)
    }

    /// 关键词搜索（/cn/search?keyword=）。
    func fetchSearch(keyword: String, page: Int) async throws -> ListPage {
        var allowed = CharacterSet.urlQueryAllowed
        allowed.remove(charactersIn: "&=+")
        let encoded = keyword.addingPercentEncoding(withAllowedCharacters: allowed) ?? keyword
        return try await fetchList(path: "search?keyword=\(encoded)", page: page)
    }

    /// 详情页：信息 + 分集 embed。
    func fetchDetail(id: String, fallbackTitle: String) async throws -> (VideoDetail, [Episode]) {
        let html = try await fetchHTML(cnURL("v/\(id)"))
        return HTMLParser.parseDetail(html, fallbackTitle: fallbackTitle)
    }

    /// 顶部导航菜单（从 /cn 首页解析）。
    func fetchNavigation() async throws -> [MenuSection] {
        let html = try await fetchHTML(cnURL(""))
        return HTMLParser.parseNavigation(html)
    }

    /// 索引页条目（类别/制作商/系列/女演员）。
    func fetchIndex(path: String) async throws -> [IndexItem] {
        let html = try await fetchHTML(cnURL(path))
        return HTMLParser.parseIndexItems(html)
    }

    /// 由分集 embed URL 直连解析 m3u8：
    /// GET {embed origin}/stream?id={/e/ 后的 hash}，返回 media.stream。
    /// embed 域名可能轮换，一律从分集 URL 解析 origin，不硬编码。
    /// 返回播放地址与必须携带的 Referer（m3u8/分片不带 Referer 返回 403）。
    func resolveStream(episode: Episode) async throws -> (url: URL, referer: String) {
        guard let embedURL = URL(string: episode.embedURL),
              let scheme = embedURL.scheme,
              let host = embedURL.host,
              let hash = embedURL.pathComponents.last(where: { $0 != "/" && !$0.isEmpty })
        else { throw SiteError.streamUnavailable }

        var components = URLComponents()
        components.scheme = scheme
        components.host = host
        components.port = embedURL.port
        components.path = "/stream"
        components.queryItems = [URLQueryItem(name: "id", value: hash)]
        guard let streamAPI = components.url else { throw SiteError.streamUnavailable }

        var request = URLRequest(url: streamAPI)
        request.setValue(Self.userAgent, forHTTPHeaderField: "User-Agent")
        request.setValue("application/json, text/plain, */*", forHTTPHeaderField: "Accept")
        request.setValue(episode.embedURL, forHTTPHeaderField: "Referer")

        let (data, response) = try await session.data(for: request)
        if let http = response as? HTTPURLResponse, !(200..<300).contains(http.statusCode) {
            throw SiteError.http(http.statusCode)
        }
        let decoded = try JSONDecoder().decode(StreamResponse.self, from: data)
        guard decoded.status == "ok",
              let stream = decoded.media?.stream,
              let url = URL(string: stream),
              url.scheme == "https" || url.scheme == "http"
        else { throw SiteError.streamUnavailable }
        return (url, episode.embedURL)
    }

    /// 可用性检测：请求 https://123av.com/cn 并返回耗时（毫秒）。
    func measureLatency() async throws -> Int {
        let start = Date()
        _ = try await fetchHTML(cnURL(""))
        return Int(Date().timeIntervalSince(start) * 1000)
    }
}

private struct StreamResponse: Decodable {
    var status: String
    var media: Media?

    struct Media: Decodable {
        var stream: String?
        var vtt: String?
    }
}
