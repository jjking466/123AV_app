import SwiftUI

extension Notification.Name {
    /// 底栏搜索圆钮（外部站）：通知当前站点页展开站内搜索。
    static let openSiteSearch = Notification.Name("openSiteSearch")
}

/// 根视图（安卓 MainActivity 布局）：开屏海报墙 -> 四页（首页/其他/收藏/我的）
/// + 悬浮胶囊玻璃底栏与独立搜索圆钮，向下滑动收缩、向上恢复。
struct ContentView: View {
    @EnvironmentObject private var display: DisplayStore
    @EnvironmentObject private var siteStore: SiteStore
    @StateObject private var navState = NavCompactState()
    @State private var showSplash = true
    @State private var selectedTab: AppTab = .home
    @State private var showSearch = false

    var body: some View {
        ZStack {
            AppBackgroundView()
            pageStack
            if !showSplash {
                VStack {
                    Spacer()
                    FloatingNavBar(
                        selected: selectedTab,
                        compact: navState.compact,
                        onSelect: { tab in
                            selectedTab = tab
                            navState.reset()
                        },
                        onSearch: openSearch)
                }
                .transition(.move(edge: .bottom).combined(with: .opacity))
            }
            if showSplash {
                SplashView {
                    withAnimation(.easeOut(duration: 0.3)) {
                        showSplash = false
                    }
                }
                .transition(.opacity)
                .zIndex(1)
            }
        }
        // 开屏硬上限：2.6 秒强制进主页（SplashView 内另有 2.5 秒看门狗，双保险）。
        .task {
            try? await Task.sleep(nanoseconds: 2_600_000_000)
            if showSplash {
                withAnimation(.easeOut(duration: 0.3)) { showSplash = false }
            }
        }
        .statusBarHidden(display.immersiveFullscreen)
        .simultaneousGesture(
            DragGesture(minimumDistance: 12)
                .onChanged { value in
                    navState.reportDrag(translation: value.translation.height)
                }
                .onEnded { _ in navState.endDrag() })
        .sheet(isPresented: $showSearch) {
            NavigationStack {
                SearchView()
                    .toolbar {
                        ToolbarItem(placement: .cancellationAction) {
                            Button("关闭") { showSearch = false }
                        }
                    }
            }
        }
    }

    /// 四页常驻保状态（安卓 when 切换的等价体验，滚动位置不丢）。
    private var pageStack: some View {
        ZStack {
            page(.home) { HomeView() }
            page(.other) { BrowseView() }
            page(.favorites) { FavoritesView() }
            page(.profile) { ProfileView() }
        }
    }

    private func page<Content: View>(
        _ tab: AppTab, @ViewBuilder content: () -> Content
    ) -> some View {
        NavigationStack {
            content()
                .toolbar(.hidden, for: .navigationBar)
        }
        .opacity(selectedTab == tab ? 1 : 0)
        .allowsHitTesting(selectedTab == tab)
        .zIndex(selectedTab == tab ? 1 : 0)
    }

    /// 搜索圆钮：回首页；123AV 打开搜索页，外部站展开站内搜索（安卓一致）。
    private func openSearch() {
        selectedTab = .home
        navState.reset()
        if siteStore.current.kind == .main123 {
            showSearch = true
        } else {
            NotificationCenter.default.post(name: .openSiteSearch, object: nil)
        }
    }
}
