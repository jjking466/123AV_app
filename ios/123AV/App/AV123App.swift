import AVFoundation
import SwiftUI

@main
struct AV123App: App {
    @StateObject private var favorites = FavoritesStore()
    @StateObject private var siteStore = SiteStore()
    @StateObject private var background = BackgroundStore()
    @StateObject private var account = AccountStore()
    @StateObject private var searchHistory = SearchHistoryStore()
    @StateObject private var display = DisplayStore()

    init() {
        // 播放时忽略静音开关，与主流视频 App 行为一致。
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .moviePlayback)
        try? AVAudioSession.sharedInstance().setActive(true)
    }

    var body: some Scene {
        WindowGroup {
            ContentView()
                .environmentObject(favorites)
                .environmentObject(siteStore)
                .environmentObject(background)
                .environmentObject(account)
                .environmentObject(searchHistory)
                .environmentObject(display)
                .onAppear {
                    favorites.account = account.currentUser
                }
        }
    }
}
