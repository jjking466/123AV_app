import Foundation

/// 外部站点配置：与安卓 v1.1.4 ExternalSiteScreen.kt 的 ExtSiteConfig 一一对应。
enum ExtSiteKind { case main123, missav, javdb, aplovesoon, hohoj, genericDirect, genericWeb, helloav }

struct ExtCategory: Identifiable, Hashable {
    var name: String
    var path: String
    var id: String { path + "|" + name }
}

struct ExtSiteConfig: Identifiable {
    var kind: ExtSiteKind
    var siteId: String
    var titleMain: String
    var titleAccent: String
    var baseUrl: String
    var categories: [ExtCategory]
    var useWebViewExtract: Bool
    var linkRegex: String = ""
    var detailPath: String = ""
    var searchPath: String = ""
    var pageStyle: String = "query_page"
    var loginUrl: String = ""
    var detailWebView: Bool = false
    var mirrors: [String] = []
    var id: String { siteId }
    var displayName: String { titleMain + titleAccent }
}

enum SiteCatalog {
    /// 34 站：123AV + MissAV + 32 外部站（MelonsTube 已删除，与安卓 v1.1.4 一致）。
    static let all: [ExtSiteConfig] = [main123, missav] + external

    static let main123 = ExtSiteConfig(
        kind: .main123, siteId: "123av_com", titleMain: "123", titleAccent: "AV",
        baseUrl: "https://123av.com",
        categories: [ExtCategory(name: "全部", path: "all"), ExtCategory(name: "新发布", path: "new"),
                     ExtCategory(name: "最近更新", path: "recent"), ExtCategory(name: "正在观看", path: "hot"),
                     ExtCategory(name: "未审查", path: "uncensored")],
        useWebViewExtract: false)

    static let missav = ExtSiteConfig(
        kind: .missav, siteId: "missav_ws", titleMain: "Miss", titleAccent: "AV",
        baseUrl: "https://missav.ws",
        categories: [ExtCategory(name: "全部", path: "/cn"), ExtCategory(name: "新发布", path: "/cn/new"),
                     ExtCategory(name: "最近发行", path: "/cn/release"), ExtCategory(name: "今日热门", path: "/cn/today-hot"),
                     ExtCategory(name: "本周热门", path: "/cn/weekly-hot"), ExtCategory(name: "本月热门", path: "/cn/monthly-hot"),
                     ExtCategory(name: "无码流出", path: "/cn/uncensored-leak"), ExtCategory(name: "FC2", path: "/cn/fc2")],
        useWebViewExtract: true,
        linkRegex: "missav\\.ws/cn/([a-z0-9][a-z0-9\\-_]*)",
        detailPath: "/cn/{id}", searchPath: "/cn/search/{q}")

    static let external: [ExtSiteConfig] = [
        ExtSiteConfig(kind: .javdb, siteId: "javdb_com", titleMain: "Jav", titleAccent: "DB", baseUrl: "https://javdb.com",
            categories: [ExtCategory(name: "全部", path: "/"), ExtCategory(name: "有码", path: "/censored"), ExtCategory(name: "无码", path: "/uncensored"), ExtCategory(name: "欧美", path: "/western"), ExtCategory(name: "FC2", path: "/fc2"), ExtCategory(name: "女优", path: "/actors"), ExtCategory(name: "片商", path: "/makers")],
            useWebViewExtract: true, linkRegex: "", detailPath: "", searchPath: "", pageStyle: "query_page"),
        ExtSiteConfig(kind: .aplovesoon, siteId: "aplovesoon_com", titleMain: "AV", titleAccent: "Porn", baseUrl: "https://aplovesoon.com",
            categories: [ExtCategory(name: "全部", path: "/"), ExtCategory(name: "日本AV", path: "/riben-av/"), ExtCategory(name: "国产", path: "/guochan-av/"), ExtCategory(name: "短视频", path: "/short-video/"), ExtCategory(name: "短剧", path: "/short-drama/")],
            useWebViewExtract: false, linkRegex: "", detailPath: "", searchPath: "", pageStyle: "query_page"),
        ExtSiteConfig(kind: .hohoj, siteId: "hohoj_tv", titleMain: "HoHo", titleAccent: "J", baseUrl: "https://hohoj.tv",
            categories: [ExtCategory(name: "全部", path: "/"), ExtCategory(name: "有码", path: "/search?type=censored&order=latest"), ExtCategory(name: "无码", path: "/search?type=uncensored"), ExtCategory(name: "中文", path: "/search?type=chinese"), ExtCategory(name: "欧美", path: "/search?type=europe"), ExtCategory(name: "丝袜美腿", path: "/main_ctg?id=1&name=x"), ExtCategory(name: "强奸凌辱", path: "/main_ctg?id=2&name=x"), ExtCategory(name: "主奴调教", path: "/main_ctg?id=3&name=x"), ExtCategory(name: "制服诱惑", path: "/main_ctg?id=4&name=x"), ExtCategory(name: "多P群交", path: "/main_ctg?id=5&name=x"), ExtCategory(name: "角色剧情", path: "/main_ctg?id=6&name=x"), ExtCategory(name: "出轨", path: "/main_ctg?id=7&name=x"), ExtCategory(name: "乱伦", path: "/main_ctg?id=8&name=x"), ExtCategory(name: "巨乳美乳", path: "/main_ctg?id=9&name=x"), ExtCategory(name: "潮吹放尿", path: "/main_ctg?id=10&name=x"), ExtCategory(name: "走后门", path: "/main_ctg?id=11&name=x"), ExtCategory(name: "内射受孕", path: "/main_ctg?id=12&name=x"), ExtCategory(name: "女优", path: "/all_models")],
            useWebViewExtract: false, linkRegex: "", detailPath: "", searchPath: "", pageStyle: "query_page"),
        ExtSiteConfig(kind: .genericDirect, siteId: "mjv001_com", titleMain: "MJV", titleAccent: "18AV", baseUrl: "https://mjv001.com",
            categories: [ExtCategory(name: "全部", path: "/zh/"), ExtCategory(name: "中文字幕", path: "/zh/chinese_list/all/1.html"), ExtCategory(name: "有码", path: "/zh/censored_list/all/1.html"), ExtCategory(name: "无码破解", path: "/zh/reducing-mosaic_list/all/1.html"), ExtCategory(name: "无码", path: "/zh/uncensored_list/all/1.html"), ExtCategory(name: "素人", path: "/zh/amateurjav_list/all/1.html"), ExtCategory(name: "国产自拍", path: "/zh/dt_list/all/1.html"), ExtCategory(name: "H动画", path: "/zh/animation_list/all/1.html"), ExtCategory(name: "同人", path: "/zh/doujin_list/all/1.html")],
            useWebViewExtract: false, linkRegex: "/zh/([A-Za-z0-9\\-]+_content/\\d+/[^/]+\\.html)", detailPath: "/zh/{id}", searchPath: "/zh/fc_search/all/{q}/1.html", pageStyle: "mjv_list"),
        ExtSiteConfig(kind: .genericWeb, siteId: "jable_tv", titleMain: "Jable", titleAccent: ".TV", baseUrl: "https://jable.tv",
            categories: [ExtCategory(name: "全部", path: "/"), ExtCategory(name: "最新", path: "/new-release/"), ExtCategory(name: "热门", path: "/hot/"), ExtCategory(name: "最近更新", path: "/latest-updates/"), ExtCategory(name: "中文字幕", path: "/categories/chinese-subtitle/"), ExtCategory(name: "有码", path: "/categories/censored/"), ExtCategory(name: "无码", path: "/categories/uncensored/")],
            useWebViewExtract: true, linkRegex: "/videos/([a-z0-9\\-]+)/", detailPath: "/videos/{id}/", searchPath: "/search/{q}/", pageStyle: "query_page"),
        ExtSiteConfig(kind: .genericDirect, siteId: "jav_guru", titleMain: "Jav", titleAccent: "Guru", baseUrl: "https://jav.guru",
            categories: [ExtCategory(name: "全部", path: "/"), ExtCategory(name: "有码", path: "/category/censored/"), ExtCategory(name: "无码", path: "/category/uncensored/"), ExtCategory(name: "FC2", path: "/category/fc2/")],
            useWebViewExtract: false, linkRegex: "jav\\.guru/(\\d+/[^/]+)/", detailPath: "/{id}/", searchPath: "/?s={q}", pageStyle: "path_page"),
        ExtSiteConfig(kind: .genericWeb, siteId: "javdock_com", titleMain: "Jav", titleAccent: "Dock", baseUrl: "https://www.javdock.com",
            categories: [ExtCategory(name: "全部", path: "/"), ExtCategory(name: "有码", path: "/category/censored/"), ExtCategory(name: "无码", path: "/category/uncensored/")],
            useWebViewExtract: true, linkRegex: "javdock\\.com/([a-z0-9\\-]{4,})/", detailPath: "/{id}/", searchPath: "/?s={q}", pageStyle: "path_page"),
        ExtSiteConfig(kind: .genericDirect, siteId: "javmost_ws", titleMain: "Jav", titleAccent: "Most", baseUrl: "https://www.javmost.ws",
            categories: [ExtCategory(name: "全部", path: "/"), ExtCategory(name: "有码", path: "/censored/1/"), ExtCategory(name: "无码", path: "/uncensored/1/"), ExtCategory(name: "薄码", path: "/reducing-mosaic/1/")],
            useWebViewExtract: false, linkRegex: "javmost\\.ws/([A-Za-z0-9\\-]{4,})/", detailPath: "/{id}/", searchPath: "/search/{q}/1/", pageStyle: "path_page"),
        ExtSiteConfig(kind: .genericDirect, siteId: "cosplaytele_com", titleMain: "Cosplay", titleAccent: "Tele", baseUrl: "https://cosplaytele.com",
            categories: [ExtCategory(name: "全部", path: "/"), ExtCategory(name: "视频", path: "/category/video-cosplayyy/"), ExtCategory(name: "写真", path: "/category/cosplay/"), ExtCategory(name: "Cosplay Nude", path: "/category/cosplay-nudee/"), ExtCategory(name: "Cosplay Ero", path: "/category/cosplay-ero/"), ExtCategory(name: "24小时", path: "/24-hours/"), ExtCategory(name: "3天", path: "/3-day/"), ExtCategory(name: "7天", path: "/7-day/")],
            useWebViewExtract: false, linkRegex: "cosplaytele\\.com/([a-z0-9\\-]{3,})/", detailPath: "/{id}/", searchPath: "/?s={q}", pageStyle: "path_page"),
        ExtSiteConfig(kind: .genericDirect, siteId: "rouvod_xyz", titleMain: "肉", titleAccent: "视频", baseUrl: "https://rouvod.xyz",
            categories: [ExtCategory(name: "全部", path: "/home"), ExtCategory(name: "国产AV", path: "/t/國產AV"), ExtCategory(name: "日本", path: "/t/日本"), ExtCategory(name: "自拍流出", path: "/t/自拍流出"), ExtCategory(name: "探花", path: "/t/探花"), ExtCategory(name: "OnlyFans", path: "/t/OnlyFans"), ExtCategory(name: "麻豆传媒", path: "/t/麻豆傳媒")],
            useWebViewExtract: false, linkRegex: "/v/([A-Za-z0-9]+)", detailPath: "/v/{id}", searchPath: "/search?q={q}", pageStyle: "query_page"),
        ExtSiteConfig(kind: .genericWeb, siteId: "supjav_com", titleMain: "Sup", titleAccent: "Jav", baseUrl: "https://supjav.com",
            categories: [ExtCategory(name: "全部", path: "/zh"), ExtCategory(name: "薄码", path: "/zh/category/reducing-mosaic"), ExtCategory(name: "有码", path: "/zh/category/censored"), ExtCategory(name: "无码", path: "/zh/category/uncensored"), ExtCategory(name: "中文字幕", path: "/zh/category/chinese-subtitle")],
            useWebViewExtract: true, linkRegex: "supjav\\.com/zh/(\\d+)\\.html", detailPath: "/zh/{id}.html", searchPath: "/zh/?s={q}", pageStyle: "path_page"),
        ExtSiteConfig(kind: .genericDirect, siteId: "javchu_com", titleMain: "Jav", titleAccent: "Chu", baseUrl: "https://javchu.com",
            categories: [ExtCategory(name: "全部", path: "/"), ExtCategory(name: "日本AV", path: "/search?genre=%E6%97%A5%E6%9C%ACAV"), ExtCategory(name: "中文字幕", path: "/search?tags%5B%5D=%E4%B8%AD%E6%96%87%E5%AD%97%E5%B9%95"), ExtCategory(name: "素人业余", path: "/search?genre=%E7%B4%A0%E4%BA%BA%E6%A5%AD%E9%A4%98"), ExtCategory(name: "高清无码", path: "/search?genre=%E9%AB%98%E6%B8%85%E7%84%A1%E7%A2%BC"), ExtCategory(name: "AI解码", path: "/search?genre=AI%E8%A7%A3%E7%A2%BC"), ExtCategory(name: "国产AV", path: "/search?genre=%E5%9C%8B%E7%94%A2AV"), ExtCategory(name: "国产素人", path: "/search?genre=%E5%9C%8B%E7%94%A2%E7%B4%A0%E4%BA%BA"), ExtCategory(name: "最新上市", path: "/search?sort=%E6%9C%80%E6%96%B0%E4%B8%8A%E5%B8%82"), ExtCategory(name: "FC2", path: "/search?query=FC2")],
            useWebViewExtract: false, linkRegex: "javchu\\.com/watch\\?v=(\\d+)", detailPath: "/watch?v={id}", searchPath: "/search?query={q}", pageStyle: "query_page"),
        ExtSiteConfig(kind: .genericDirect, siteId: "coser_tv", titleMain: "Coser", titleAccent: ".TV", baseUrl: "https://coser.tv",
            categories: [ExtCategory(name: "全部作品", path: "/zh-hans/latest/"), ExtCategory(name: "本周热门", path: "/zh-hans/trending/"), ExtCategory(name: "最多观看", path: "/zh-hans/most-viewed/"), ExtCategory(name: "原神", path: "/zh-hans/series/genshin-impact/"), ExtCategory(name: "崩坏：星穹铁道", path: "/zh-hans/series/honkai-star-rail/"), ExtCategory(name: "hololive", path: "/zh-hans/series/hololive/"), ExtCategory(name: "鸣潮", path: "/zh-hans/series/wuthering-waves/"), ExtCategory(name: "胜利女神：妮姬", path: "/zh-hans/series/goddess-of-victory-nikke/"), ExtCategory(name: "蔚蓝档案", path: "/zh-hans/series/blue-archive/"), ExtCategory(name: "绝区零", path: "/zh-hans/series/zenless-zone-zero/"), ExtCategory(name: "Re:从零开始", path: "/zh-hans/series/rezero/"), ExtCategory(name: "彩虹社", path: "/zh-hans/series/nijisanji/"), ExtCategory(name: "王者荣耀", path: "/zh-hans/series/honor-of-kings/"), ExtCategory(name: "命运-冠位指定", path: "/zh-hans/series/fategrand-order/"), ExtCategory(name: "赛马娘", path: "/zh-hans/series/uma-musume/")],
            useWebViewExtract: false, linkRegex: "/zh-hans/post/([a-z0-9\\\\-]+)/", detailPath: "/zh-hans/post/{id}/", searchPath: "/zh-hans/search/?q={q}", pageStyle: "query_page"),
        ExtSiteConfig(kind: .genericDirect, siteId: "wumaobi_com", titleMain: "无毛", titleAccent: "逼", baseUrl: "https://wumaobi.com",
            categories: [ExtCategory(name: "全部", path: "/"), ExtCategory(name: "推荐", path: "/recommend"), ExtCategory(name: "FC2", path: "/series/FC2"), ExtCategory(name: "流出", path: "/series/Leak"), ExtCategory(name: "cos", path: "/search/cos"), ExtCategory(name: "乱交", path: "/search/%E4%B9%B1%E4%BA%A4"), ExtCategory(name: "巨乳", path: "/search/%E5%B7%A8%E4%B9%B3"), ExtCategory(name: "爆乳", path: "/search/%E7%88%86%E4%B9%B3"), ExtCategory(name: "美乳", path: "/search/%E7%BE%8E%E4%B9%B3"), ExtCategory(name: "素人", path: "/search/%E7%B4%A0%E4%BA%BA"), ExtCategory(name: "潮吹", path: "/search/%E6%BD%AE%E5%90%B9%E3%81%8D"), ExtCategory(name: "3P", path: "/search/3P"), ExtCategory(name: "骑乘位", path: "/search/%E9%A8%8E%E4%B9%97%E4%BD%8D"), ExtCategory(name: "野外", path: "/search/%E9%87%8E%E5%A4%96"), ExtCategory(name: "泳装", path: "/search/%E6%B0%B4%E7%9D%80"), ExtCategory(name: "按摩", path: "/search/%E3%83%9E%E3%83%83%E3%82%B5%E3%83%BC%E3%82%B8"), ExtCategory(name: "女仆", path: "/search/%E3%83%A1%E3%83%89"), ExtCategory(name: "白人", path: "/search/%E7%99%BD%E4%BA%BA"), ExtCategory(name: "图集", path: "/gallery"), ExtCategory(name: "女优", path: "/actress")],
            useWebViewExtract: false, linkRegex: "wumaobi\\.com/(\\d+-\\d+-\\d+\\.html)", detailPath: "/{id}", searchPath: "/search/{q}", pageStyle: "wmb_page"),
        ExtSiteConfig(kind: .genericDirect, siteId: "cospuri_com", titleMain: "Cos", titleAccent: "Puri", baseUrl: "https://www.cospuri.com",
            categories: [ExtCategory(name: "全部", path: "/samples"), ExtCategory(name: "最新更新", path: "/updates"), ExtCategory(name: "Cosplay", path: "/samples?channel=cosplay"), ExtCategory(name: "Sex", path: "/samples?tag=Sex"), ExtCategory(name: "Latex", path: "/samples?tag=Latex"), ExtCategory(name: "POV", path: "/samples?tag=POV"), ExtCategory(name: "Cat Ears", path: "/samples?tag=Cat-Ears"), ExtCategory(name: "Creampie", path: "/samples?tag=Creampie"), ExtCategory(name: "Blowjob", path: "/samples?tag=Blowjob"), ExtCategory(name: "Massage", path: "/samples?tag=Massage")],
            useWebViewExtract: false, linkRegex: "/sample\\?id=([a-z0-9]+)", detailPath: "/sample?id={id}", searchPath: "/samples?tag={q}", pageStyle: "query_page"),
        ExtSiteConfig(kind: .genericDirect, siteId: "legsjapan_com", titleMain: "Legs", titleAccent: "Japan", baseUrl: "https://www.legsjapan.com",
            categories: [ExtCategory(name: "全部", path: "/"), ExtCategory(name: "Samples", path: "/")],
            useWebViewExtract: false, linkRegex: "/en/girl/([A-Za-z0-9\\-]+)", detailPath: "/en/girl/{id}", searchPath: "/?s={q}", pageStyle: "query_page", loginUrl: "https://www.legsjapan.com/en/login"),
        ExtSiteConfig(kind: .genericWeb, siteId: "javbus_com", titleMain: "Jav", titleAccent: "Bus", baseUrl: "https://www.javbus.com",
            categories: [ExtCategory(name: "全部", path: "/"), ExtCategory(name: "有码", path: "/"), ExtCategory(name: "无码", path: "/uncensored"), ExtCategory(name: "有码类别", path: "/genre"), ExtCategory(name: "无码类别", path: "/uncensored/genre"), ExtCategory(name: "有码女优", path: "/actresses"), ExtCategory(name: "无码女优", path: "/uncensored/actresses"), ExtCategory(name: "欧美", path: "/western")],
            useWebViewExtract: true, linkRegex: "javbus\\.com/([A-Za-z0-9\\-]{3,})", detailPath: "/{id}", searchPath: "/search/{q}", pageStyle: "javbus_page"),
        ExtSiteConfig(kind: .genericDirect, siteId: "kissjav_li", titleMain: "Kiss", titleAccent: "JAV", baseUrl: "https://kissjav.li",
            categories: [ExtCategory(name: "全部", path: "/latest-updates/"), ExtCategory(name: "Videos", path: "/latest-updates/"), ExtCategory(name: "KVIP", path: "/categories/vip/"), ExtCategory(name: "JVIP", path: "/categories/jvip/"), ExtCategory(name: "HOT", path: "/most-popular/"), ExtCategory(name: "Korean", path: "/categories/korean-porn/"), ExtCategory(name: "Korean BJ", path: "/categories/korean-bj/"), ExtCategory(name: "JAV", path: "/categories/jav/"), ExtCategory(name: "FC2PPV", path: "/categories/fc2ppv/"), ExtCategory(name: "MyFans", path: "/categories/myfans/"), ExtCategory(name: "Voyeur", path: "/categories/voyeur-jp/"), ExtCategory(name: "Playlists", path: "/playlists/"), ExtCategory(name: "Categories", path: "/categories/")],
            useWebViewExtract: false, linkRegex: "/video/(\\d+/[^/\"]+)", detailPath: "/video/{id}/", searchPath: "/search/?q={q}", pageStyle: "kvs_page"),
        ExtSiteConfig(kind: .genericDirect, siteId: "kanav_ad", titleMain: "Kan", titleAccent: "AV", baseUrl: "https://kanav.ad",
            categories: [ExtCategory(name: "全部", path: "/"), ExtCategory(name: "中文字幕", path: "/index.php/vod/type/id/1.html"), ExtCategory(name: "自拍泄密", path: "/index.php/vod/type/id/30.html"), ExtCategory(name: "探花约炮", path: "/index.php/vod/type/id/31.html"), ExtCategory(name: "主播录制", path: "/index.php/vod/type/id/32.html"), ExtCategory(name: "里番", path: "/index.php/vod/type/id/25.html"), ExtCategory(name: "泡面番", path: "/index.php/vod/type/id/26.html"), ExtCategory(name: "3D动画", path: "/index.php/vod/type/id/28.html"), ExtCategory(name: "同人作品", path: "/index.php/vod/type/id/29.html"), ExtCategory(name: "热门", path: "/index.php/label/hot.html")],
            useWebViewExtract: false, linkRegex: "/index\\.php/vod/play/id/(\\d+)/", detailPath: "/index.php/vod/play/id/{id}/sid/1/nid/1.html", searchPath: "/index.php/vod/search/wd/{q}.html", pageStyle: "kanav_page"),
        ExtSiteConfig(kind: .genericDirect, siteId: "pornbest_org", titleMain: "Porn", titleAccent: "Best", baseUrl: "https://www.pornbest.org",
            categories: [ExtCategory(name: "全部", path: "/"), ExtCategory(name: "热播", path: "/?sort=hits"), ExtCategory(name: "日本无码", path: "/c/23"), ExtCategory(name: "中文字幕", path: "/c/9"), ExtCategory(name: "欧美精品", path: "/c/25"), ExtCategory(name: "日韩无码", path: "/c/82"), ExtCategory(name: "AV明星", path: "/c/78"), ExtCategory(name: "无码专区", path: "/c/113"), ExtCategory(name: "动漫精品", path: "/c/87"), ExtCategory(name: "亚洲情色", path: "/c/134"), ExtCategory(name: "巨乳美乳", path: "/c/64"), ExtCategory(name: "SWAG", path: "/c/100"), ExtCategory(name: "AV解说", path: "/c/32")],
            useWebViewExtract: false, linkRegex: "pornbest\\.org/(\\d{4,})", detailPath: "/{id}", searchPath: "/?q={q}", pageStyle: "query_page", detailWebView: true, mirrors: ["https://pornbest.org"]),
        ExtSiteConfig(kind: .genericDirect, siteId: "hpjav_com", titleMain: "HP", titleAccent: "JAV", baseUrl: "https://hpjav.com",
            categories: [ExtCategory(name: "全部", path: "/index.php?sort=latest"), ExtCategory(name: "热门", path: "/popular.php"), ExtCategory(name: "剧集", path: "/episodes.php"), ExtCategory(name: "JVIP", path: "/category.php?slug=jvip"), ExtCategory(name: "Voyeur JP", path: "/category.php?slug=voyeur-jp")],
            useWebViewExtract: false, linkRegex: "video\\.php\\?slug=([a-z0-9\\-]+)", detailPath: "/video.php?slug={id}", searchPath: "/?s={q}", pageStyle: "query_page", detailWebView: true),
        ExtSiteConfig(kind: .genericDirect, siteId: "jav777_xyz", titleMain: "JAV", titleAccent: "777", baseUrl: "https://www.jav777.xyz",
            categories: [ExtCategory(name: "全部", path: "/"), ExtCategory(name: "免费A片", path: "/category/%e6%97%a0%e4%bf%ae%e6%ad%a3"), ExtCategory(name: "字幕あり", path: "/category/%e5%ad%97%e5%b9%95%e3%81%82%e3%82%8a")],
            useWebViewExtract: false, linkRegex: "jav777\\.xyz/([^/\"]+\\.html)", detailPath: "/{id}", searchPath: "/?s={q}", pageStyle: "path_page", mirrors: ["https://jav777.xyz"]),
        ExtSiteConfig(kind: .helloav, siteId: "helloavgirls_com", titleMain: "HelloAV", titleAccent: "Girls", baseUrl: "https://helloavgirls.com",
            categories: [ExtCategory(name: "全部", path: "/"), ExtCategory(name: "有码", path: "/label/8"), ExtCategory(name: "无码", path: "/label/9"), ExtCategory(name: "中文字幕", path: "/label/17"), ExtCategory(name: "E罩杯", path: "/label/15"), ExtCategory(name: "SM", path: "/label/14"), ExtCategory(name: "大橋未久", path: "/label/5"), ExtCategory(name: "上原亞衣", path: "/label/6"), ExtCategory(name: "明日花", path: "/label/7"), ExtCategory(name: "北川瞳", path: "/label/18")],
            useWebViewExtract: false, linkRegex: "", detailPath: "/av/{id}", searchPath: "", pageStyle: "query_page", mirrors: ["https://www.helloavgirls.com"]),
        ExtSiteConfig(kind: .genericDirect, siteId: "91porna_com", titleMain: "91", titleAccent: "Porna", baseUrl: "https://91porna.com",
            categories: [ExtCategory(name: "全部", path: "/comic/index/video?category=new_update"), ExtCategory(name: "热门排行榜", path: "/comic/index/video?category=now_month_hot"), ExtCategory(name: "国产原创", path: "/comic/index/video?category=original"), ExtCategory(name: "多P群交", path: "/comic/av/relvideo?model=1&type=theme&order=week"), ExtCategory(name: "无码解放", path: "/comic/av/relvideo?model=12&type=theme&order=week"), ExtCategory(name: "中文字幕", path: "/comic/av/relvideo?model=5&type=theme&order=week"), ExtCategory(name: "SM调教", path: "/comic/av/relvideo?model=7&type=theme&order=week"), ExtCategory(name: "熟女", path: "/comic/index/search?keyword=%E7%86%9F%E5%A5%B3"), ExtCategory(name: "成人动漫", path: "/comic/index/search?keyword=%E5%8A%A8%E6%BC%AB"), ExtCategory(name: "内射中出", path: "/comic/index/search?keyword=%E5%86%85%E5%B0%84"), ExtCategory(name: "会所按摩", path: "/comic/index/search?keyword=%E6%8C%89%E6%91%A9"), ExtCategory(name: "91探花", path: "/comic/index/search?keyword=%E6%8E%A2%E8%8A%B1"), ExtCategory(name: "三级片", path: "/comic/index/search?keyword=%E4%B8%89%E7%BA%A7%E7%89%87"), ExtCategory(name: "巨乳", path: "/comic/index/search?keyword=%E5%B7%A8%E4%B9%B3")],
            useWebViewExtract: false, linkRegex: "/comic/index/(?:av)?detail\\?video_key=([A-Za-z0-9]+)", detailPath: "/comic/index/detail?video_key={id}", searchPath: "/comic/index/search?keyword={q}", pageStyle: "query_page"),
        ExtSiteConfig(kind: .genericDirect, siteId: "dfjav_com", titleMain: "飞机", titleAccent: "AV", baseUrl: "https://dfjav.com",
            categories: [ExtCategory(name: "全部", path: "/"), ExtCategory(name: "日韩影片", path: "/category/%e6%97%a5%e9%9f%93%e5%bd%b1%e7%89%87/"), ExtCategory(name: "本土自拍", path: "/category/%e6%9c%ac%e5%9c%9f%e8%87%aa%e6%8b%8d/"), ExtCategory(name: "卡通漫画", path: "/category/%e5%8d%a1%e9%80%9a%e6%bc%ab%e7%95%ab/"), ExtCategory(name: "中文字幕", path: "/tag/%e4%b8%ad%e6%96%87%e5%ad%97%e5%b9%95/"), ExtCategory(name: "无码", path: "/tag/%e7%84%a1%e7%a2%bc/")],
            useWebViewExtract: false, linkRegex: "dfjav\\.com/((?:%[0-9a-f]{2}|[a-z0-9\\-]){8,})/", detailPath: "/{id}/", searchPath: "/?s={q}", pageStyle: "query_page"),
        ExtSiteConfig(kind: .genericDirect, siteId: "someav_com", titleMain: "Some", titleAccent: "AV", baseUrl: "https://someav.com",
            categories: [ExtCategory(name: "全部", path: "/cn"), ExtCategory(name: "国产AV", path: "/cn/guochan"), ExtCategory(name: "日本AV", path: "/cn/riben"), ExtCategory(name: "欧美", path: "/cn/oumei"), ExtCategory(name: "动漫", path: "/cn/dongman"), ExtCategory(name: "无码", path: "/cn/wuma"), ExtCategory(name: "素人", path: "/cn/suren"), ExtCategory(name: "国产探花", path: "/cn/guochantanhua"), ExtCategory(name: "国产主播", path: "/cn/guochanzhubo"), ExtCategory(name: "吃瓜黑料", path: "/cn/chiguaheiliao"), ExtCategory(name: "国产自拍", path: "/cn/guochanzipai"), ExtCategory(name: "国产网红", path: "/cn/guochanwanghong"), ExtCategory(name: "国产户外", path: "/cn/guochanhuwai"), ExtCategory(name: "NTR绿帽", path: "/cn/ntr"), ExtCategory(name: "SM虐待", path: "/cn/sm"), ExtCategory(name: "麻豆传媒", path: "/cn/madouchuanmei"), ExtCategory(name: "糖心传媒", path: "/cn/tangxinchuanmei"), ExtCategory(name: "蜜桃传媒", path: "/cn/mitaochuanmei"), ExtCategory(name: "91传媒", path: "/cn/91chuanmei"), ExtCategory(name: "巨乳美乳", path: "/cn/jurumeiru"), ExtCategory(name: "人妻熟女", path: "/cn/renqishunv"), ExtCategory(name: "日本精品", path: "/cn/ribenjingpin"), ExtCategory(name: "日本有码", path: "/cn/ribenyouma"), ExtCategory(name: "中文字幕", path: "/cn/zhongwenzimu"), ExtCategory(name: "高清无码", path: "/cn/gaoqingwuma"), ExtCategory(name: "里番中字", path: "/cn/lifanzhongzi"), ExtCategory(name: "3D动漫", path: "/cn/3Ddongman"), ExtCategory(name: "FC2", path: "/cn/FC2"), ExtCategory(name: "HEYZO", path: "/cn/HEYZO"), ExtCategory(name: "东京热", path: "/cn/tokyohot"), ExtCategory(name: "一本道", path: "/cn/1pondo"), ExtCategory(name: "无码流出", path: "/cn/uncensored-leak")],
            useWebViewExtract: false, linkRegex: "/cn/video/(\\d+)", detailPath: "/cn/video/{id}", searchPath: "/cn/search/{q}", pageStyle: "query_page"),
        ExtSiteConfig(kind: .genericDirect, siteId: "porn87_tv", titleMain: "Porn", titleAccent: "87", baseUrl: "https://porn87.tv",
            categories: [ExtCategory(name: "全部", path: "/main/tag?lineup=create_time"), ExtCategory(name: "中港台", path: "/main/tag?name=%E4%B8%AD%E6%B8%AF%E5%8F%B0"), ExtCategory(name: "高清日本AV", path: "/main/tag?name=%E9%AB%98%E6%B8%85%E6%97%A5%E6%9C%ACAV"), ExtCategory(name: "教師", path: "/main/tag?name=%E6%95%99%E5%B8%AB"), ExtCategory(name: "人妻", path: "/main/tag?name=%E4%BA%BA%E5%A6%BB"), ExtCategory(name: "做愛", path: "/main/tag?name=%E5%81%9A%E6%84%9B"), ExtCategory(name: "口交", path: "/main/tag?name=%E5%8F%A3%E4%BA%A4"), ExtCategory(name: "肛交", path: "/main/tag?name=%E8%82%9B%E4%BA%A4"), ExtCategory(name: "足交", path: "/main/tag?name=%E8%B6%B3%E4%BA%A4"), ExtCategory(name: "中出", path: "/main/tag?name=%E4%B8%AD%E5%87%BA"), ExtCategory(name: "多P", path: "/main/tag?name=%E5%A4%9AP"), ExtCategory(name: "偷拍", path: "/main/tag?name=%E5%81%B7%E6%8B%8D"), ExtCategory(name: "白虎", path: "/main/tag?name=%E7%99%BD%E8%99%8E"), ExtCategory(name: "名人明星", path: "/main/tag?name=%E5%90%8D%E4%BA%BA%E6%98%8E%E6%98%9F"), ExtCategory(name: "辦公室", path: "/main/tag?name=%E8%BE%A6%E5%85%AC%E5%AE%A4"), ExtCategory(name: "制服", path: "/main/tag?name=%E5%88%B6%E6%9C%8D"), ExtCategory(name: "絲襪", path: "/main/tag?name=%E7%B5%B2%E8%A5%AA"), ExtCategory(name: "素人", path: "/main/tag?name=%E7%B4%A0%E4%BA%BA"), ExtCategory(name: "潮吹", path: "/main/tag?name=%E6%BD%AE%E5%90%B9"), ExtCategory(name: "自慰", path: "/main/tag?name=%E8%87%AA%E6%85%B0"), ExtCategory(name: "巨乳", path: "/main/tag?name=%E5%B7%A8%E4%B9%B3"), ExtCategory(name: "顏射口爆", path: "/main/tag?name=%E9%A1%8F%E5%B0%84%E5%8F%A3%E7%88%86"), ExtCategory(name: "凌辱虐待", path: "/main/tag?name=%E5%87%8C%E8%BE%B1%E8%99%90%E5%BE%85"), ExtCategory(name: "新馬泰", path: "/main/tag?name=%E6%96%B0%E9%A6%AC%E6%B3%B0"), ExtCategory(name: "日韓", path: "/main/tag?name=%E6%97%A5%E9%9F%93"), ExtCategory(name: "歐美", path: "/main/tag?name=%E6%AD%90%E7%BE%8E"), ExtCategory(name: "女優無碼片流出", path: "/main/tag?name=%E5%A5%B3%E5%84%AA%E7%84%A1%E7%A2%BC%E7%89%87%E6%B5%81%E5%87%BA"), ExtCategory(name: "無碼JAV", path: "/main/tag?name=%E7%84%A1%E7%A2%BCJAV"), ExtCategory(name: "戶外室外", path: "/main/tag?name=%E6%88%B6%E5%A4%96%E5%AE%A4%E5%A4%96"), ExtCategory(name: "美尻", path: "/main/tag?name=%E7%BE%8E%E5%B0%BB"), ExtCategory(name: "美腿", path: "/main/tag?name=%E7%BE%8E%E8%85%BF"), ExtCategory(name: "乳交", path: "/main/tag?name=%E4%B9%B3%E4%BA%A4"), ExtCategory(name: "可愛", path: "/main/tag?name=%E5%8F%AF%E6%84%9B")],
            useWebViewExtract: false, linkRegex: "/main/html\\?id=(\\d+)", detailPath: "/main/html?id={id}", searchPath: "/main/search?name={q}", pageStyle: "zero_page"),
        ExtSiteConfig(kind: .genericDirect, siteId: "playav_tv", titleMain: "Play", titleAccent: "AV", baseUrl: "https://playav.tv",
            categories: [ExtCategory(name: "全部", path: "/"), ExtCategory(name: "欧美", path: "/t/23/"), ExtCategory(name: "日本有码", path: "/t/21/"), ExtCategory(name: "日本无码", path: "/t/22/"), ExtCategory(name: "国产", path: "/t/20/"), ExtCategory(name: "动漫", path: "/t/24/"), ExtCategory(name: "热门视频", path: "/label/rank/by/hits_week/"), ExtCategory(name: "最新", path: "/label/new/")],
            useWebViewExtract: false, linkRegex: "/v/(\\d+)/", detailPath: "/v/{id}/sid/1/nid/1/", searchPath: "/s/wd/{q}/", pageStyle: "path_page"),
        ExtSiteConfig(kind: .genericDirect, siteId: "69vj_com", titleMain: "69", titleAccent: "VJ", baseUrl: "https://69vj.com",
            categories: [ExtCategory(name: "全部", path: "/"), ExtCategory(name: "凌辱调教", path: "/bdsm"), ExtCategory(name: "AV女优", path: "/topic/av%E5%A5%B3%E5%84%AA"), ExtCategory(name: "VR", path: "/topic/vr"), ExtCategory(name: "日本", path: "/topic/%E6%97%A5%E6%9C%AC"), ExtCategory(name: "无码JAV", path: "/topic/%E7%84%A1%E7%A2%BCjav"), ExtCategory(name: "调教", path: "/topic/%E8%AA%BF%E6%95%99"), ExtCategory(name: "按摩", path: "/topic/%E6%8C%89%E6%91%A9")],
            useWebViewExtract: false, linkRegex: "/video/(\\d+-[^/]+\\.html)", detailPath: "/video/{id}", searchPath: "/search/?q={q}", pageStyle: "path_page"),
        ExtSiteConfig(kind: .genericWeb, siteId: "airav_io", titleMain: "Air", titleAccent: "AV", baseUrl: "https://airav.io",
            categories: [ExtCategory(name: "全部", path: "/")],
            useWebViewExtract: true, linkRegex: "airav\\.io/([a-z0-9\\-]{4,})/", detailPath: "/{id}/", searchPath: "/search/{q}", pageStyle: "query_page"),
        ExtSiteConfig(kind: .genericWeb, siteId: "xmorex_com", titleMain: "X", titleAccent: "MoreX", baseUrl: "https://cn.xmorex.com",
            categories: [ExtCategory(name: "全部", path: "/")],
            useWebViewExtract: true, linkRegex: "xmorex\\.com/([a-z0-9\\-]{4,})/", detailPath: "/{id}/", searchPath: "/search/{q}", pageStyle: "query_page", mirrors: ["https://xmorex.com"]),
        ExtSiteConfig(kind: .genericWeb, siteId: "javrate_com", titleMain: "Jav", titleAccent: "Rate", baseUrl: "https://javrate.com",
            categories: [ExtCategory(name: "全部", path: "/")],
            useWebViewExtract: true, linkRegex: "javrate\\.com/([a-z0-9\\-]{4,})/", detailPath: "/{id}/", searchPath: "/?s={q}", pageStyle: "query_page", mirrors: ["https://www.javrate.com"]),
    ]

    static func config(for siteId: String) -> ExtSiteConfig {
        all.first { $0.siteId == siteId } ?? main123
    }
}
