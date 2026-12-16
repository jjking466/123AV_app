import Foundation

/// 本地收藏：按离线账号隔离，访客收藏登录后合并（与安卓一致）。
@MainActor
final class FavoritesStore: ObservableObject {
    @Published private(set) var items: [VideoItem] = []

    /// 当前账号（nil 为访客）。切换时重新加载并合并访客收藏。
    var account: String? {
        didSet {
            if account != nil { mergeGuestFavorites() }
            load()
        }
    }

    private var defaultsKey: String {
        account.map { "favorites.user.\($0)" } ?? "favorites.guest"
    }

    init() {
        load()
    }

    func contains(_ item: VideoItem) -> Bool {
        items.contains { $0.id == item.id }
    }

    func toggle(_ item: VideoItem) {
        if let index = items.firstIndex(where: { $0.id == item.id }) {
            items.remove(at: index)
        } else {
            items.insert(item, at: 0)
        }
        save()
    }

    func remove(_ item: VideoItem) {
        items.removeAll { $0.id == item.id }
        save()
    }

    private func mergeGuestFavorites() {
        guard let data = UserDefaults.standard.data(forKey: "favorites.guest"),
              let guest = try? JSONDecoder().decode([VideoItem].self, from: data),
              !guest.isEmpty
        else { return }
        var merged = loadItems(forKey: defaultsKey)
        for item in guest where !merged.contains(where: { $0.id == item.id }) {
            merged.append(item)
        }
        if let encoded = try? JSONEncoder().encode(merged) {
            UserDefaults.standard.set(encoded, forKey: defaultsKey)
        }
        UserDefaults.standard.removeObject(forKey: "favorites.guest")
    }

    private func loadItems(forKey key: String) -> [VideoItem] {
        // 兼容旧版 favorites.v1（123AV 收藏）
        let keys = key == "favorites.guest" ? [key, "favorites.v1"] : [key]
        for candidate in keys {
            if let data = UserDefaults.standard.data(forKey: candidate),
               let decoded = try? JSONDecoder().decode([VideoItem].self, from: data) {
                return decoded
            }
        }
        return []
    }

    private func load() {
        items = loadItems(forKey: defaultsKey)
    }

    private func save() {
        if let data = try? JSONEncoder().encode(items) {
            UserDefaults.standard.set(data, forKey: defaultsKey)
        }
    }
}
