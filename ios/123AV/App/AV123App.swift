import AVFoundation
import SwiftUI

@main
struct AV123App: App {
    @StateObject private var favorites = FavoritesStore()

    init() {
        // 播放时忽略静音开关，与主流视频 App 行为一致。
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .moviePlayback)
        try? AVAudioSession.sharedInstance().setActive(true)
    }

    var body: some Scene {
        WindowGroup {
            ContentView()
                .environmentObject(favorites)
        }
    }
}
