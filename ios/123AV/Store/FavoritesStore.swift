import Foundation

/// 本地收藏（云端收藏接口已变更且带验证码，iOS 版只做本地存储）。
@MainActor
final class FavoritesStore: ObservableObject {
    @Published private(set) var items: [VideoItem] = []

    private let defaultsKey = "favorites.v1"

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

    private func load() {
        guard let data = UserDefaults.standard.data(forKey: defaultsKey),
              let decoded = try? JSONDecoder().decode([VideoItem].self, from: data)
        else { return }
        items = decoded
    }

    private func save() {
        if let data = try? JSONEncoder().encode(items) {
            UserDefaults.standard.set(data, forKey: defaultsKey)
        }
    }
}
