import Foundation

/// 零依赖 HTML 解析：用 NSRegularExpression 对照 Android 版 Jsoup 选择器逻辑实现。
/// 选择器依据 2026-12 站点新结构实测（div.card、.pager__*、nav.nav、
/// dl.watch__info、player(JSON.parse(...)) 等）。
enum HTMLParser {

    // MARK: - 基础工具

    private static func matches(_ pattern: String, in text: String) -> [NSTextCheckingResult] {
        guard let regex = try? NSRegularExpression(
            pattern: pattern,
            options: [.dotMatchesLineSeparators, .caseInsensitive]
        ) else { return [] }
        let range = NSRange(text.startIndex..<text.endIndex, in: text)
        return regex.matches(in: text, range: range)
    }

    private static func firstMatch(_ pattern: String, in text: String) -> NSTextCheckingResult? {
        matches(pattern, in: text).first
    }

    private static func group(_ result: NSTextCheckingResult, _ index: Int, in text: String) -> String {
        guard index < result.numberOfRanges,
              let range = Range(result.range(at: index), in: text) else { return "" }
        return String(text[range])
    }

    /// 去掉 HTML 标签并折叠空白。
    static func stripTags(_ html: String) -> String {
        let noTags = html.replacingOccurrences(
            of: "<[^>]+>", with: " ", options: .regularExpression
        )
        return decodeEntities(noTags)
            .components(separatedBy: .whitespacesAndNewlines)
            .filter { !$0.isEmpty }
            .joined(separator: " ")
    }

    /// 常见 HTML 实体解码（含数字实体）。
    static func decodeEntities(_ text: String) -> String {
        var result = text
        let named: [(String, String)] = [
            ("&amp;", "&"), ("&lt;", "<"), ("&gt;", ">"),
            ("&quot;", "\""), ("&#39;", "'"), ("&apos;", "'"),
            ("&nbsp;", " ")
        ]
        for (entity, value) in named {
            result = result.replacingOccurrences(of: entity, with: value)
        }
        // 数字实体 &#123; / &#x1F600;（用 NSMutableString 从后往前替换，
        // 避免 String 索引在修改后失效）。
        let mutable = NSMutableString(string: result)
        for match in matches(#"&#(x?[0-9a-fA-F]+);"#, in: result).reversed() {
            let codeText = group(match, 1, in: result)
            let value: UInt32?
            if codeText.hasPrefix("x") || codeText.hasPrefix("X") {
                value = UInt32(codeText.dropFirst(), radix: 16)
            } else {
                value = UInt32(codeText, radix: 10)
            }
            if let value = value, let scalar = UnicodeScalar(value) {
                mutable.replaceCharacters(in: match.range, with: String(scalar))
            }
        }
        return mutable as String
    }

    // MARK: - 视频列表

    /// 解析列表页：div.card 卡片 + 分页。
    static func parseVideoList(_ html: String) -> ListPage {
        var videos: [VideoItem] = []
        // 按卡片起始标记切分；推荐区 Alpine 模板卡片 href 为 :href 绑定，
        // 不含真实 /v/ 链接，会在下面被跳过。
        let chunks = html.components(separatedBy: "<div class=\"card\"")
        for chunk in chunks.dropFirst() {
            guard let linkMatch = firstMatch(
                #"<a class="card__link" href="([^"]+)"[^>]*>(.*?)</a>"#, in: chunk
            ) else { continue }
            let href = group(linkMatch, 1, in: chunk)
            guard href.contains("/v/") else { continue }
            let title = stripTags(group(linkMatch, 2, in: chunk))
            guard !title.isEmpty else { continue }

            let id = href
                .components(separatedBy: "?").first?
                .components(separatedBy: "/").last ?? ""
            guard !id.isEmpty else { continue }

            var cover: String?
            if let imgMatch = firstMatch(#"<img class="card__img" src="([^"]+)""#, in: chunk) {
                cover = decodeEntities(group(imgMatch, 1, in: chunk))
            }
            var duration = ""
            if let durMatch = firstMatch(#"<span class="card__dur">([^<]*)</span>"#, in: chunk) {
                duration = stripTags(group(durMatch, 1, in: chunk))
            }
            var views = ""
            if let viewsMatch = firstMatch(#"class="card__views"[^>]*>(.*?)</span>"#, in: chunk) {
                views = stripTags(group(viewsMatch, 1, in: chunk))
            }

            videos.append(VideoItem(
                id: id, title: title, duration: duration, coverURL: cover, views: views
            ))
        }
        return ListPage(videos: videos, pagination: parsePagination(html))
    }

    /// 分页：.pager__pages a.is-on 为当前页，.pager__total 形如 "/ 5000"。
    static func parsePagination(_ html: String) -> Pagination {
        var current = 1
        if let match = firstMatch(#"class="is-on"[^>]*>\s*(\d+)"#, in: html),
           let page = Int(group(match, 1, in: html)) {
            current = page
        }
        var total = current
        if let match = firstMatch(#"pager__total">\s*/\s*([0-9,]+)"#, in: html),
           let pages = Int(group(match, 1, in: html).replacingOccurrences(of: ",", with: "")) {
            total = max(total, pages)
        }
        // 兜底：分页链接中最大的 page 参数。
        for match in matches(#"[?&]page=(\d+)"#, in: html) {
            if let page = Int(group(match, 1, in: html)) {
                total = max(total, page)
            }
        }
        return Pagination(currentPage: current, totalPages: total)
    }

    // MARK: - 导航菜单

    /// 解析顶部导航：nav.nav .nav__item，子项在 .dropdown__inner a。
    static func parseNavigation(_ html: String) -> [MenuSection] {
        var sections: [MenuSection] = []
        var topLinks: [MenuItem] = []

        let chunks = html.components(separatedBy: "<div class=\"nav__item\">")
        for chunk in chunks.dropFirst() {
            guard let linkMatch = firstMatch(
                #"<a class="nav__link" href="([^"]*)"[^>]*>(.*?)</a>"#, in: chunk
            ) else { continue }
            let href = group(linkMatch, 1, in: chunk)
            let title = stripTags(group(linkMatch, 2, in: chunk))
            guard !title.isEmpty else { continue }

            // 下拉子项：取 dropdown__inner 到其闭合 </div> 之间的链接。
            var subItems: [MenuItem] = []
            if let innerRange = chunk.range(of: "dropdown__inner\">") {
                let rest = String(chunk[innerRange.upperBound...])
                let inner = rest.components(separatedBy: "</div>").first ?? ""
                for match in matches(#"<a href="([^"]+)"[^>]*>(.*?)</a>"#, in: inner) {
                    let subHref = group(match, 1, in: inner)
                    let subTitle = stripTags(group(match, 2, in: inner))
                    if !subTitle.isEmpty && subHref != "#" {
                        subItems.append(MenuItem(title: subTitle, href: subHref))
                    }
                }
            }

            if !subItems.isEmpty {
                sections.append(MenuSection(title: title, items: subItems))
            } else if !href.isEmpty && href != "#" {
                topLinks.append(MenuItem(title: title, href: href))
            }
        }

        if !topLinks.isEmpty {
            sections.insert(MenuSection(title: "发现", items: topLinks), at: 0)
        }
        return sections
    }

    // MARK: - 索引页（类别/制作商/系列/女演员）

    /// 解析索引条目：a.gchip / a.mcard / a.srow / a.actress__name。
    static func parseIndexItems(_ html: String) -> [IndexItem] {
        var items: [IndexItem] = []
        var seen = Set<String>()

        let anchorPattern = #"<a class="(?:gchip|mcard|srow)" href="([^"]+)"[^>]*>(.*?)</a>"#
        for match in matches(anchorPattern, in: html) {
            let href = group(match, 1, in: html)
            let body = group(match, 2, in: html)
            var name = ""
            if let nameMatch = firstMatch(#"__name">([^<]+)<"#, in: body) {
                name = stripTags(group(nameMatch, 1, in: body))
            }
            if name.isEmpty { name = stripTags(body) }
            var count = ""
            if let countMatch = firstMatch(#"__(?:count|meta)">([^<]+)<"#, in: body) {
                count = stripTags(group(countMatch, 1, in: body))
            }
            if !name.isEmpty && !seen.contains(href) {
                seen.insert(href)
                items.append(IndexItem(name: name, href: href, count: count))
            }
        }

        if items.isEmpty {
            let actressPattern = #"<a class="actress__name" href="([^"]+)"[^>]*>(.*?)</a>"#
            for match in matches(actressPattern, in: html) {
                let href = group(match, 1, in: html)
                let name = stripTags(group(match, 2, in: html))
                if !name.isEmpty && !seen.contains(href) {
                    seen.insert(href)
                    items.append(IndexItem(name: name, href: href, count: ""))
                }
            }
        }
        return items
    }

    // MARK: - 详情与分集

    /// 解析详情页：标题、信息行与分集 embed。
    static func parseDetail(_ html: String, fallbackTitle: String) -> (VideoDetail, [Episode]) {
        var detail = VideoDetail()
        detail.title = fallbackTitle
        if let match = firstMatch(#"<h1[^>]*>(.*?)</h1>"#, in: html) {
            let title = stripTags(group(match, 1, in: html))
            if !title.isEmpty { detail.title = title }
        }
        if let match = firstMatch(#"property="og:image" content="([^"]+)""#, in: html) {
            detail.coverURL = decodeEntities(group(match, 1, in: html))
        }

        // 信息行：<div class="watch__info-row"> <dt>标签</dt> <dd>值</dd> </div>
        let rowPattern = #"watch__info-row">\s*<dt>(.*?)</dt>\s*<dd[^>]*>(.*?)</dd>"#
        for match in matches(rowPattern, in: html) {
            let label = stripTags(group(match, 1, in: html))
            let valueHTML = group(match, 2, in: html)
            let chips = parseChips(valueHTML)
            switch label {
            case "代码":
                detail.code = stripTags(valueHTML)
            case "类型":
                detail.typeName = stripTags(valueHTML)
            case "发布日期":
                detail.releaseDate = stripTags(valueHTML)
            case "时长":
                detail.duration = stripTags(valueHTML)
            case "演员", "女演员":
                detail.performers = chips
            case "制作商", "制作人":
                detail.maker = chips.first
            case "系列":
                detail.series = chips.first
            case "类别":
                detail.genres = chips
            case "标签":
                detail.tags = chips
            default:
                break
            }
        }

        return (detail, parseEpisodes(html))
    }

    private static func parseChips(_ html: String) -> [ChipLink] {
        matches(#"<a class="chip" href="([^"]+)"[^>]*>(.*?)</a>"#, in: html).map { match in
            ChipLink(
                name: stripTags(group(match, 2, in: html)),
                href: group(match, 1, in: html)
            )
        }.filter { !$0.name.isEmpty }
    }

    /// 解析 player(JSON.parse('[...]'), ...) 内嵌的分集数组。
    /// 数组是 JS 单引号字符串字面量，含 \u0022、\/ 等转义，先反转义再按 JSON 解析。
    static func parseEpisodes(_ html: String) -> [Episode] {
        let markers: [(String, Character)] = [
            ("player(JSON.parse('", "'"),
            ("player(JSON.parse(\"", "\"")
        ]
        for (marker, quote) in markers {
            guard let markerRange = html.range(of: marker) else { continue }
            var raw = ""
            var index = markerRange.upperBound
            while index < html.endIndex {
                let char = html[index]
                if char == "\\" {
                    let next = html.index(after: index)
                    if next < html.endIndex {
                        raw.append(char)
                        raw.append(html[next])
                        index = html.index(after: next)
                        continue
                    }
                }
                if char == quote { break }
                raw.append(char)
                index = html.index(after: index)
            }

            let json = unescapeJSString(raw)
            guard let data = json.data(using: .utf8),
                  let array = try? JSONSerialization.jsonObject(with: data) as? [[String: Any]]
            else { continue }

            let episodes = array.compactMap { object -> Episode? in
                guard let url = object["url"] as? String, !url.isEmpty else { return nil }
                let number = (object["number"] as? NSNumber)?.intValue ?? 0
                let name = (object["name"] as? String) ?? ""
                return Episode(number: number, name: name, embedURL: url)
            }
            if !episodes.isEmpty {
                return episodes.sorted { $0.number < $1.number }
            }
        }
        return []
    }

    /// JS 字符串反转义：处理 \uXXXX、\\、\/、\'、\"、\n、\t、\r。
    private static func unescapeJSString(_ text: String) -> String {
        var result = ""
        result.reserveCapacity(text.count)
        var index = text.startIndex
        while index < text.endIndex {
            let char = text[index]
            guard char == "\\" else {
                result.append(char)
                index = text.index(after: index)
                continue
            }
            let nextIndex = text.index(after: index)
            guard nextIndex < text.endIndex else { break }
            let next = text[nextIndex]
            if next == "u" {
                let hexStart = text.index(after: nextIndex)
                if let hexEnd = text.index(hexStart, offsetBy: 4, limitedBy: text.endIndex),
                   let value = UInt32(text[hexStart..<hexEnd], radix: 16),
                   let scalar = UnicodeScalar(value) {
                    result.append(Character(scalar))
                    index = hexEnd
                    continue
                }
            }
            switch next {
            case "n": result.append("\n")
            case "t": result.append("\t")
            case "r": result.append("\r")
            default: result.append(next)
            }
            index = text.index(after: nextIndex)
        }
        return result
    }
}
