import SwiftUI

/// 全应用背景：流动颜色（3 色块缓慢漂移）/ 自定义图片 / 默认渐变，
/// 与安卓 BackgroundManager 一致。详情/播放页同步全局背景。
struct AppBackgroundView: View {
    @EnvironmentObject private var background: BackgroundStore
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        Group {
            switch background.mode {
            case .image:
                if let image = background.image {
                    Image(uiImage: image)
                        .resizable()
                        .scaledToFill()
                        .overlay(Color.black.opacity(colorScheme == .dark ? 0.25 : 0.05))
                } else {
                    flowBackground
                }
            case .flow:
                flowBackground
            case .gradient:
                LinearGradient(
                    colors: colorScheme == .dark
                        ? [Color(red: 0.10, green: 0.08, blue: 0.14),
                           Color(red: 0.16, green: 0.07, blue: 0.12),
                           Color(red: 0.06, green: 0.10, blue: 0.16)]
                        : [Color(red: 0.99, green: 0.94, blue: 0.96),
                           Color(red: 0.96, green: 0.95, blue: 1.00),
                           Color(red: 0.93, green: 0.98, blue: 0.99)],
                    startPoint: .topLeading, endPoint: .bottomTrailing)
            }
        }
        .ignoresSafeArea()
    }

    private var flowBackground: some View {
        TimelineView(.animation(minimumInterval: 1.0 / 30.0)) { timeline in
            let t = timeline.date.timeIntervalSinceReferenceDate
            GeometryReader { geo in
                ZStack {
                    (colorScheme == .dark ? Color.black : Color.white)
                    ForEach(Array(background.flowColors.enumerated()), id: \.offset) { index, color in
                        let phase = Double(index) * 2.1
                        let x = geo.size.width * (0.25 + 0.25 * Double(index)
                            + 0.18 * sin(t / 9.0 + phase))
                        let y = geo.size.height * (0.30 + 0.20 * Double(index)
                            + 0.15 * cos(t / 11.0 + phase))
                        Circle()
                            .fill(RadialGradient(
                                colors: [color.opacity(colorScheme == .dark ? 0.55 : 0.65),
                                         color.opacity(0)],
                                center: .center, startRadius: 0,
                                endRadius: geo.size.width * 0.55))
                            .frame(width: geo.size.width * 1.1,
                                   height: geo.size.width * 1.1)
                            .position(x: x, y: y)
                    }
                }
            }
        }
    }
}

/// 模糊封面加载页：封面放大模糊作背景 + 加载指示（与安卓一致）。
struct BlurredCoverLoadingView: View {
    var coverURL: String?
    var text: String = "正在加载…"

    var body: some View {
        ZStack {
            if let coverURL = coverURL, let url = URL(string: coverURL) {
                AsyncImage(url: url) { phase in
                    if let image = phase.image {
                        image.resizable().scaledToFill()
                    } else {
                        Color.black
                    }
                }
                .blur(radius: 40)
                .overlay(Color.black.opacity(0.35))
                .clipped()
            } else {
                Color.black
            }
            VStack(spacing: 12) {
                ProgressView().tint(.white)
                Text(text)
                    .font(.footnote)
                    .foregroundColor(.white.opacity(0.85))
            }
        }
    }
}
