import SwiftUI

/// 与安卓 v1.1.4 一致的局内布局组件：悬浮胶囊底栏 + 独立搜索圆钮、
/// 首页标题图标 + 实时时钟、栏目 chips、固定封面高度卡片、分页条。
/// 玻璃效果仍走 iOS 26 Liquid Glass（GlassStyle）。

enum GlassPalette {
    static let accent = Color(red: 0.910, green: 0.353, blue: 0.514)      // #E85A83
    static let accentDeep = Color(red: 0.780, green: 0.180, blue: 0.380)
}

enum AppTab: String, CaseIterable {
    case home, other, favorites, profile

    var label: String {
        switch self {
        case .home: return "首页"
        case .other: return "其他"
        case .favorites: return "收藏"
        case .profile: return "我的"
        }
    }

    var icon: String {
        switch self {
        case .home: return "house.fill"
        case .other: return "list.bullet"
        case .favorites: return "heart.fill"
        case .profile: return "person.fill"
        }
    }
}

/// 底栏滑动收缩状态：累计位移超过 140 才切换（与安卓 NestedScroll 一致），
/// 方向反转重新累计，切换页面恢复展开。
@MainActor
final class NavCompactState: ObservableObject {
    @Published private(set) var compact = false
    private var accumulated: CGFloat = 0
    private var lastTranslation: CGFloat = 0

    /// 拖动手势位移（translation.height）：上滑为负 = 内容向下滚动。
    func reportDrag(translation: CGFloat) {
        let dy = translation - lastTranslation
        lastTranslation = translation
        if (dy < 0 && accumulated > 0) || (dy > 0 && accumulated < 0) {
            accumulated = 0
        }
        accumulated += dy
        if accumulated < -140 && !compact {
            compact = true
            accumulated = 0
        } else if accumulated > 140 && compact {
            compact = false
            accumulated = 0
        }
    }

    func endDrag() { lastTranslation = 0 }

    func reset() {
        compact = false
        accumulated = 0
        lastTranslation = 0
    }
}

/// 悬浮大胶囊玻璃底栏 + 右侧独立圆形玻璃搜索按钮（安卓 AppNavigationBar）。
/// 收缩时只留图标，尺寸由同一进度插值，420ms 缓动。
struct FloatingNavBar: View {
    let selected: AppTab
    let compact: Bool
    let onSelect: (AppTab) -> Void
    let onSearch: () -> Void

    var body: some View {
        let progress: CGFloat = compact ? 1 : 0
        HStack(spacing: 10) {
            GlassGroup(spacing: 18) {
                HStack(spacing: 2) {
                    ForEach(AppTab.allCases, id: \.self) { tab in
                        navItem(tab, progress: progress)
                    }
                }
                .padding(.horizontal, 6 - progress)
                .padding(.vertical, 4)
                .glassCapsule()
            }
            Button(action: onSearch) {
                Image(systemName: "magnifyingglass")
                    .font(.system(size: 27 - 4 * progress, weight: .semibold))
                    .foregroundColor(GlassPalette.accentDeep)
                    .frame(width: 60 - 10 * progress, height: 60 - 10 * progress)
                    .glassCircle(tint: GlassPalette.accent.opacity(0.35))
            }
            .buttonStyle(.plain)
            .accessibilityLabel("搜索")
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 8)
        .animation(.timingCurve(0.4, 0, 0.2, 1, duration: 0.42), value: compact)
    }

    private func navItem(_ tab: AppTab, progress: CGFloat) -> some View {
        let isSelected = tab == selected
        return Button {
            onSelect(tab)
        } label: {
            VStack(spacing: 0) {
                Image(systemName: tab.icon)
                    .font(.system(size: 27 - 4 * progress))
                Text(tab.label)
                    .font(.system(size: 12, weight: isSelected ? .bold : .medium))
                    .lineLimit(1)
                    .frame(height: 15 * (1 - progress))
                    .opacity(max(0, 1 - progress * 1.6))
                    .clipped()
            }
            .foregroundColor(isSelected ? .white : .secondary)
            .padding(.horizontal, 17 - 2 * progress)
            .padding(.vertical, 5 + 3 * progress)
            .background {
                if isSelected {
                    Capsule().fill(LinearGradient(
                        colors: [GlassPalette.accent.opacity(0.92),
                                 GlassPalette.accentDeep.opacity(0.88)],
                        startPoint: .topLeading, endPoint: .bottomTrailing))
                }
            }
            .contentShape(Capsule())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(tab.label)
    }
}

/// 应用图标（与安卓 app_logo 一致的粉色播放键图，代码绘制避免资源缺失）。
struct AppLogoView: View {
    var size: CGFloat = 38

    var body: some View {
        ZStack {
            RoundedRectangle(cornerRadius: size * 0.26)
                .fill(LinearGradient(
                    colors: [Color(red: 1.0, green: 0.62, blue: 0.76),
                             GlassPalette.accent,
                             GlassPalette.accentDeep],
                    startPoint: .topLeading, endPoint: .bottomTrailing))
            Image(systemName: "play.fill")
                .font(.system(size: size * 0.42, weight: .bold))
                .foregroundColor(.white)
                .offset(x: size * 0.03)
        }
        .frame(width: size, height: size)
    }
}

/// 首页实时时钟：HH 粉色 + mm 默认色，每分钟刷新（安卓 HomeClock）。
struct HomeClockView: View {
    var body: some View {
        TimelineView(.periodic(from: .now, by: 20)) { timeline in
            let parts = Calendar.current.dateComponents(
                [.hour, .minute], from: timeline.date)
            HStack(spacing: 0) {
                Text(String(format: "%02d:", parts.hour ?? 0))
                    .foregroundColor(GlassPalette.accent)
                Text(String(format: "%02d", parts.minute ?? 0))
            }
            .font(.system(size: 12, weight: .bold))
        }
    }
}

/// 顶部栏：图标 38 + 双色标题 + 时钟，右侧玻璃圆钮（安卓 TopAppBar）。
struct AndroidHeader<Trailing: View>: View {
    let titleMain: String
    let titleAccent: String
    var subtitle: String? = nil
    var showsClock: Bool = true
    @ViewBuilder var trailing: Trailing

    var body: some View {
        HStack(spacing: 8) {
            AppLogoView(size: 38)
            VStack(alignment: .leading, spacing: 0) {
                HStack(spacing: 0) {
                    Text(titleMain)
                        .font(.system(size: 16, weight: .bold))
                    Text(titleAccent)
                        .font(.system(size: 16, weight: .bold))
                        .foregroundColor(GlassPalette.accent)
                }
                if showsClock {
                    HomeClockView()
                } else if let subtitle = subtitle {
                    Text(subtitle)
                        .font(.system(size: 12))
                        .foregroundColor(.secondary)
                        .lineLimit(1)
                }
            }
            Spacer()
            trailing
        }
        .padding(.horizontal, 16)
        .padding(.top, 6)
        .padding(.bottom, 4)
    }
}

/// 44pt 粉色半透明玻璃圆形图标按钮（安卓 glassCircle + AccentDeep 图标）。
struct GlassIconButton: View {
    let systemImage: String
    let label: String
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Image(systemName: systemImage)
                .font(.system(size: 22, weight: .medium))
                .foregroundColor(GlassPalette.accentDeep)
                .frame(width: 44, height: 44)
                .glassCircle(tint: GlassPalette.accent.opacity(0.35))
        }
        .buttonStyle(.plain)
        .accessibilityLabel(label)
    }
}

/// 栏目 chips 行（安卓 CategoryTabs：图标+文字、圆角 20、间距 10、内边距 16/10）。
struct CategoryChipsRow: View {
    struct Item: Identifiable {
        let name: String
        var icon: String? = nil
        var id: String { name }
    }

    let items: [Item]
    @Binding var selected: String
    var onSelect: (String) -> Void = { _ in }

    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            GlassGroup(spacing: 16) {
                HStack(spacing: 10) {
                    ForEach(items) { item in
                        chip(item)
                    }
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 2)
            }
        }
    }

    private func chip(_ item: Item) -> some View {
        let isSelected = item.name == selected
        return Button {
            withAnimation(.easeInOut(duration: 0.3)) { selected = item.name }
            onSelect(item.name)
        } label: {
            HStack(spacing: 8) {
                if let icon = item.icon {
                    Image(systemName: icon)
                        .font(.system(size: 18))
                }
                Text(item.name)
                    .font(.system(size: 14, weight: isSelected ? .bold : .medium))
                    .lineLimit(1)
            }
            .foregroundColor(isSelected ? .white : .secondary)
            .padding(.horizontal, 16)
            .padding(.vertical, 10)
            .glassCapsule(tint: isSelected ? GlassPalette.accent : nil,
                          interactive: true)
        }
        .buttonStyle(.plain)
    }
}

/// 固定高度封面（112pt，与安卓外部站/MissAV 卡片一致，防首行细条）：
/// 底部渐变 + 右下时长角标，失败渐变占位。
struct FixedCoverView: View {
    let coverURL: String?
    var duration: String = ""
    var height: CGFloat = 112

    var body: some View {
        ZStack(alignment: .bottomTrailing) {
            AsyncImage(url: coverURL.flatMap { URL(string: $0) }) { phase in
                switch phase {
                case .success(let image):
                    image.resizable().scaledToFill()
                default:
                    LinearGradient(
                        colors: [GlassPalette.accent.opacity(0.45),
                                 Color(red: 0.45, green: 0.35, blue: 0.75).opacity(0.55)],
                        startPoint: .topLeading, endPoint: .bottomTrailing)
                        .overlay(
                            Image(systemName: "play.circle")
                                .font(.system(size: 32))
                                .foregroundColor(.white.opacity(0.85)))
                }
            }
            .frame(maxWidth: .infinity)
            .frame(height: height)
            .clipped()
            .overlay(
                LinearGradient(
                    colors: [.clear, .black.opacity(0.45)],
                    startPoint: .center, endPoint: .bottom))
            if !duration.isEmpty {
                Text(duration)
                    .font(.system(size: 10, weight: .medium))
                    .foregroundColor(.white)
                    .padding(.horizontal, 6)
                    .padding(.vertical, 2)
                    .background(Color.black.opacity(0.75),
                                in: RoundedRectangle(cornerRadius: 4))
                    .padding(8)
            }
        }
        .frame(height: height)
    }
}

/// 分页条（安卓 PaginationComponent）：上一页 / 第 x / y 页 / 下一页 玻璃胶囊。
struct PaginationBar: View {
    let page: Int
    let totalPages: Int
    var isLoading: Bool = false
    let onPrevious: () -> Void
    let onNext: () -> Void

    var body: some View {
        HStack(spacing: 12) {
            Button(action: onPrevious) {
                HStack(spacing: 2) {
                    Image(systemName: "chevron.left")
                        .font(.system(size: 18, weight: .semibold))
                    Text("上一页").font(.system(size: 14, weight: .medium))
                }
                .foregroundColor(page > 1 ? .primary : .secondary.opacity(0.5))
                .padding(.horizontal, 12)
                .padding(.vertical, 8)
                .glassCapsule(interactive: true)
            }
            .buttonStyle(.plain)
            .disabled(page <= 1 || isLoading)

            Text("第 \(page) / \(max(totalPages, page)) 页")
                .font(.system(size: 14, weight: .medium))
                .foregroundColor(.white)
                .padding(.horizontal, 14)
                .padding(.vertical, 9)
                .glassCapsule(tint: GlassPalette.accent)

            Button(action: onNext) {
                HStack(spacing: 2) {
                    Text("下一页").font(.system(size: 14, weight: .medium))
                    Image(systemName: "chevron.right")
                        .font(.system(size: 18, weight: .semibold))
                }
                .foregroundColor(page < totalPages ? .primary : .secondary.opacity(0.5))
                .padding(.horizontal, 12)
                .padding(.vertical, 8)
                .glassCapsule(interactive: true)
            }
            .buttonStyle(.plain)
            .disabled(page >= totalPages || isLoading)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 8)
    }
}

/// 空状态（安卓 EmptyStateContent：播放图标 80 + 文案）。
struct AndroidEmptyState: View {
    var title: String = "暂无视频数据"
    var subtitle: String = "下拉刷新重新加载"
    var retryTitle: String? = nil
    var onRetry: (() -> Void)? = nil

    var body: some View {
        VStack(spacing: 16) {
            Image(systemName: "play.fill")
                .font(.system(size: 80))
                .foregroundColor(.secondary.opacity(0.5))
            Text(title)
                .font(.headline)
                .foregroundColor(.secondary)
                .multilineTextAlignment(.center)
            Text(subtitle)
                .font(.subheadline)
                .foregroundColor(.secondary.opacity(0.7))
                .multilineTextAlignment(.center)
            if let retryTitle = retryTitle, let onRetry = onRetry {
                Button(retryTitle, action: onRetry)
                    .glassButton(prominent: true)
            }
        }
        .frame(maxWidth: .infinity)
        .padding(.horizontal, 24)
        .padding(.top, 90)
    }
}

/// 加载骨架（安卓 LoadingSkeleton：5 张卡片占位）。
struct AndroidLoadingSkeleton: View {
    @State private var dim = false

    var body: some View {
        VStack(spacing: 16) {
            ForEach(0..<5, id: \.self) { _ in
                VStack(alignment: .leading, spacing: 8) {
                    RoundedRectangle(cornerRadius: 16)
                        .fill(Color.secondary.opacity(0.18))
                        .frame(height: 112)
                    RoundedRectangle(cornerRadius: 4)
                        .fill(Color.secondary.opacity(0.22))
                        .frame(maxWidth: 220)
                        .frame(height: 16)
                    RoundedRectangle(cornerRadius: 4)
                        .fill(Color.secondary.opacity(0.15))
                        .frame(maxWidth: 140)
                        .frame(height: 12)
                }
                .padding(14)
                .glassCard(cornerRadius: 20)
            }
        }
        .padding(16)
        .opacity(dim ? 0.45 : 1)
        .animation(.easeInOut(duration: 0.6).repeatForever(autoreverses: true),
                   value: dim)
        .onAppear { dim = true }
    }
}

/// 分组标题（安卓设置/其他页：titleLarge 粗体 + 说明）。
struct AndroidSectionHeader: View {
    let title: String
    var subtitle: String? = nil

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(title)
                .font(.title3)
                .fontWeight(.bold)
            if let subtitle = subtitle {
                Text(subtitle)
                    .font(.subheadline)
                    .foregroundColor(.secondary)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}
