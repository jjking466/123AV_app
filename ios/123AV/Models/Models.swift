import Foundation

/// 列表中的单个视频（对应站点 div.card 卡片）。
struct VideoItem: Identifiable, Codable, Hashable {
    /// 详情页 slug，如 "gvh-661-uncensored-leaked"，详情地址为 /cn/v/{id}。
    let id: String
    var title: String
    var duration: String
    var coverURL: String?
    var views: String

    init(id: String, title: String, duration: String = "", coverURL: String? = nil, views: String = "") {
        self.id = id
        self.title = title
        self.duration = duration
        self.coverURL = coverURL
        self.views = views
    }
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
