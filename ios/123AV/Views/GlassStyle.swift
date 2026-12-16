import SwiftUI

/// iOS 26 Liquid Glass 液态玻璃封装：iOS 26 用系统 glassEffect，
/// 低版本回退 ultraThinMaterial 毛玻璃。需 Xcode 26 SDK 编译。
extension View {
    /// 玻璃卡片（圆角矩形）。
    @ViewBuilder
    func glassCard(cornerRadius: CGFloat = 20, tint: Color? = nil) -> some View {
        if #available(iOS 26.0, *) {
            if let tint = tint {
                self.glassEffect(.regular.tint(tint), in: .rect(cornerRadius: cornerRadius))
            } else {
                self.glassEffect(.regular, in: .rect(cornerRadius: cornerRadius))
            }
        } else {
            self.background {
                RoundedRectangle(cornerRadius: cornerRadius)
                    .fill(.ultraThinMaterial)
                if let tint = tint {
                    RoundedRectangle(cornerRadius: cornerRadius)
                        .fill(tint.opacity(0.18))
                }
            }
            .overlay(
                RoundedRectangle(cornerRadius: cornerRadius)
                    .stroke(Color.white.opacity(0.25), lineWidth: 0.5)
            )
        }
    }

    /// 玻璃胶囊（chips / 角标 / 分集按钮）。selected 时带强调色 tint。
    @ViewBuilder
    func glassCapsule(tint: Color? = nil, interactive: Bool = false) -> some View {
        if #available(iOS 26.0, *) {
            if let tint = tint {
                self.glassEffect(
                    .regular.tint(tint).interactive(interactive),
                    in: .capsule
                )
            } else {
                self.glassEffect(.regular.interactive(interactive), in: .capsule)
            }
        } else {
            self.background {
                Capsule().fill(.ultraThinMaterial)
                if let tint = tint {
                    Capsule().fill(tint.opacity(0.85))
                }
            }
            .overlay(
                Capsule().stroke(Color.white.opacity(0.25), lineWidth: 0.5)
            )
        }
    }

    /// 玻璃圆形（图标按钮）。
    @ViewBuilder
    func glassCircle(tint: Color? = nil) -> some View {
        if #available(iOS 26.0, *) {
            if let tint = tint {
                self.glassEffect(.regular.tint(tint).interactive(), in: .circle)
            } else {
                self.glassEffect(.regular.interactive(), in: .circle)
            }
        } else {
            self.background {
                Circle().fill(.ultraThinMaterial)
                if let tint = tint {
                    Circle().fill(tint.opacity(0.85))
                }
            }
            .overlay(
                Circle().stroke(Color.white.opacity(0.25), lineWidth: 0.5)
            )
        }
    }

    /// 主要/次要按钮样式：iOS 26 玻璃按钮，低版本 bordered。
    @ViewBuilder
    func glassButton(prominent: Bool = false) -> some View {
        if #available(iOS 26.0, *) {
            if prominent {
                self.buttonStyle(.glassProminent)
            } else {
                self.buttonStyle(.glass)
            }
        } else {
            if prominent {
                self.buttonStyle(.borderedProminent)
            } else {
                self.buttonStyle(.bordered)
            }
        }
    }
}

/// 相邻玻璃元素组：iOS 26 用 GlassEffectContainer 融合渲染，低版本直接渲染。
struct GlassGroup<Content: View>: View {
    var spacing: CGFloat = 18
    @ViewBuilder var content: Content

    var body: some View {
        if #available(iOS 26.0, *) {
            GlassEffectContainer(spacing: spacing) {
                content
            }
        } else {
            content
        }
    }
}

/// 衬托玻璃质感的渐变背景（适配深色模式）。
struct GlassBackground: View {
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        LinearGradient(
            colors: colorScheme == .dark
                ? [
                    Color(red: 0.10, green: 0.08, blue: 0.14),
                    Color(red: 0.16, green: 0.07, blue: 0.12),
                    Color(red: 0.06, green: 0.10, blue: 0.16)
                ]
                : [
                    Color(red: 0.99, green: 0.94, blue: 0.96),
                    Color(red: 0.96, green: 0.95, blue: 1.00),
                    Color(red: 0.93, green: 0.98, blue: 0.99)
                ],
            startPoint: .topLeading,
            endPoint: .bottomTrailing
        )
        .ignoresSafeArea()
    }
}

extension View {
    /// 给页面加全局背景（流动颜色/自定义图片/默认渐变，与安卓同步）。
    func glassPageBackground() -> some View {
        self.background(AppBackgroundView())
    }
}
