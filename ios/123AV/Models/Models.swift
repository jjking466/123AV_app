import Foundation

/// 列表中的单个视频。123AV 为详情 slug；外部站 id 为 "siteId:rawId" 按站隔离。
struct VideoItem: Identifiable, Codable, Hashable {
    let id: String
    var title: String
    var duration: String
    var coverURL: String?
    var views: String
    var siteId: String

    init(id: String, title: String, duration: String = "", coverURL: String? = nil,
         views: String = "", siteId: String = "123av_com") {
        self.id = id
        self.title = title
        self.duration = duration
        self.coverURL = coverURL
        self.views = views
        self.siteId = siteId
    }

    /// 外部站原始 ID（去掉 siteId: 前缀）。
    var rawId: String {
        let prefix = siteId + ":"
        return id.hasPrefix(prefix) ? String(id.dropFirst(prefix.count)) : id
    }

    private enum CodingKeys: String, CodingKey {
        case id, title, duration, coverURL, views, siteId
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id)
        title = try c.decode(String.self, forKey: .title)
        duration = try c.decodeIfPresent(String.self, forKey: .duration) ?? ""
        coverURL = try c.decodeIfPresent(String.self, forKey: .coverURL)
        views = try c.decodeIfPresent(String.self, forKey: .views) ?? ""
        siteId = try c.decodeIfPresent(String.self, forKey: .siteId) ?? "123av_com"
    }
}

/// 播放源（JavGuru STREAM / Coser 镜像 / MJV vfcz 两档 / JAV777 原站源等）。
struct StreamSource: Identifiable, Hashable {
    var name: String
    var embedUrl: String
    var id: String { embedUrl }
}

/// 磁力/下载链接（JavDB/JavBus/JavGuru）。
struct MagnetItem: Identifiable, Hashable {
    var name: String
    var uri: String
    var meta: String
    var id: String { uri }
}

/// 外部站详情。
struct ExtDetail {
    var title: String
    var cover: String?
    var stream: String?
    var streamReferer: String = ""
    var infoText: String = ""
    var genres: [String] = []
    var magnets: [MagnetItem] = []
    var sources: [StreamSource] = []
    var images: [String] = []
}

/// 分页信息（.pager__pages a.is-on + .pager__total）。
struct Pagination: Equatable {
    var currentPage: Int
    var totalPages: Int

    var hasNextPage: Bool { currentPage < totalPages }
}

/// 一页视频列表。
struct ListPage {
    var videos: [VideoItem]
    var pagination: Pagination
}

/// 详情页分集（player(JSON.parse(...)) 内嵌的 embed 信息）。
struct Episode: Identifiable, Hashable {
    var number: Int
    var name: String
    var embedURL: String

    var id: Int { number }
}

/// 带链接的标签（演员、制作商、类别、标签等 chip）。
struct ChipLink: Hashable {
    var name: String
    var href: String
}

/// 视频详情（dl.watch__info 信息行）。
struct VideoDetail {
    var title: String = ""
    var code: String = ""
    var typeName: String = ""
    var releaseDate: String = ""
    var duration: String = ""
    var performers: [ChipLink] = []
    var maker: ChipLink?
    var series: ChipLink?
    var genres: [ChipLink] = []
    var tags: [ChipLink] = []
    var coverURL: String?
}

/// 导航菜单项。
struct MenuItem: Identifiable, Hashable {
    var title: String
    var href: String

    var id: String { href + "|" + title }
}

/// 导航菜单分组（nav.nav .nav__item + .dropdown__inner）。
struct MenuSection: Identifiable {
    var title: String
    var items: [MenuItem]

    var id: String { title }
}

/// 索引页条目（类别 a.gchip / 制作商 a.mcard / 系列 a.srow / 女演员）。
struct IndexItem: Identifiable, Hashable {
    var name: String
    var href: String
    var count: String

    var id: String { href }
}
