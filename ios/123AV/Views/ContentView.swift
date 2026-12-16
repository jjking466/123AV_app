import SwiftUI

/// 根视图：开屏海报墙 -> 底部四栏（首页 / 其他 / 收藏 / 我的）。
struct ContentView: View {
    @EnvironmentObject private var display: DisplayStore
    @State private var showSplash = true

    var body: some View {
        ZStack {
            TabView {
                NavigationStack {
                    HomeView()
                }
                .tabItem { Label("首页", systemImage: "house") }

                NavigationStack {
                    BrowseView()
                }
                .tabItem { Label("其他", systemImage: "list.bullet") }

                NavigationStack {
                    FavoritesView()
                }
                .tabItem { Label("收藏", systemImage: "heart") }

                NavigationStack {
                    ProfileView()
                }
                .tabItem { Label("我的", systemImage: "person") }
            }
            if showSplash {
                SplashView()
                    .transition(.opacity)
                    .zIndex(1)
            }
        }
        .statusBarHidden(display.immersiveFullscreen)
        .task {
            try? await Task.sleep(nanoseconds: 1_800_000_000)
            withAnimation(.easeOut(duration: 0.4)) { showSplash = false }
        }
    }
}
