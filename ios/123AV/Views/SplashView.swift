import SwiftUI

/// 开屏页（沿用安卓 SplashScreen）：黑色背景多列封面海报墙，整面 -8° 倾斜
/// 错落排布，列间竖排封面标题文字条，底部 Logo + 正在加载。
/// 封面来源周榜 /cn/all?sort=week，缓存池最多 48 张，每次随机抽 24 张；
/// 封面依次浮现，结束时化作彩色粒子向上飘散（约 850ms），点击跳过；
/// 最短展示约 1.2 秒，2.5 秒超时必进主页。
struct SplashView: View {
    let onFinished: () -> Void

    private struct SplashCover: Codable, Identifiable {
        var url: String
        var label: String
        var id: String { url }
    }

    private enum Phase { case show, particle }

    @State private var covers: [SplashCover] = SplashView.loadCachedCovers()
        .shuffled().prefix(24).map { $0 }
    @State private var phase: Phase = .show
    @State private var finished = false
    @State private var wallAlpha: Double = 1
    @State private var heroProgress: Double = 0
    @State private var particleProgress: Double = 0

    private static let cacheKey = "splash.week_cover_urls"
    private static let poolSize = 48
    private static let displayCount = 24

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            if covers.isEmpty {
                LinearGradient(
                    colors: [Color(red: 0.165, green: 0.102, blue: 0.133), .black],
                    startPoint: .top, endPoint: .bottom)
                    .ignoresSafeArea()
            } else {
                posterWall
                    .opacity(wallAlpha)
                LinearGradient(
                    stops: [
                        .init(color: .black.opacity(0.25), location: 0),
                        .init(color: .clear, location: 0.55),
                        .init(color: .black.opacity(0.92), location: 1)
                    ],
                    startPoint: .top, endPoint: .bottom)
                    .ignoresSafeArea()
                    .opacity(wallAlpha)
            }

            if phase == .particle {
                if let hero = covers.first {
                    AsyncImage(url: URL(string: hero.url)) { phase in
                        if let image = phase.image {
                            image.resizable().scaledToFill()
                        } else {
                            Color(white: 0.25)
                        }
                    }
                    .frame(width: 150, height: 150 / 0.72)
                    .clipped()
                    .clipShape(RoundedRectangle(cornerRadius: 16))
                    .scaleEffect(1 + 0.55 * heroProgress)
                    .opacity(max(0, 1 - heroProgress * 1.4))
                }
                ParticleDissolveView(progress: particleProgress)
                    .ignoresSafeArea()
            }

            VStack(spacing: 0) {
                Spacer()
                AppLogoView(size: 76)
                Spacer().frame(height: 14)
                HStack(spacing: 0) {
                    Text("123").foregroundColor(.white)
                    Text("AV").foregroundColor(GlassPalette.accent)
                }
                .font(.system(size: 28, weight: .bold))
                Spacer().frame(height: 16)
                HStack(spacing: 8) {
                    ProgressView()
                        .tint(GlassPalette.accent)
                        .scaleEffect(0.8)
                    Text("正在加载...")
                        .font(.system(size: 15))
                        .foregroundColor(.white.opacity(0.85))
                }
            }
            .padding(.bottom, 56)
            .opacity(wallAlpha)
        }
        .contentShape(Rectangle())
        .onTapGesture {
            if phase == .show {
                Task { await playParticleAndFinish() }
            } else {
                finish()
            }
        }
        .task { await run() }
    }

    // MARK: - 海报墙

    private var posterWall: some View {
        GeometryReader { geo in
            HStack(alignment: .top, spacing: 8) {
                ForEach(0..<4, id: \.self) { col in
                    if col > 0 {
                        verticalTextStrip(
                            label: covers[(col * 6) % covers.count].label)
                    }
                    VStack(spacing: 8) {
                        ForEach(0..<6, id: \.self) { row in
                            let index = col * 6 + row
                            coverCell(url: covers[index % covers.count].url,
                                      index: index,
                                      width: (geo.size.width - 24 - 3 * 26) / 4)
                        }
                    }
                    .offset(y: col % 2 == 0 ? -30 : 30)
                }
            }
            .padding(.horizontal, 8)
            .frame(width: geo.size.width, height: geo.size.height)
            .rotationEffect(.degrees(-8))
            .scaleEffect(1.35)
        }
        .ignoresSafeArea()
    }

    private func coverCell(url: String, index: Int, width: CGFloat) -> some View {
        SplashCoverCell(url: url, index: index, width: width)
    }

    /// 竖排重复文字条：对应列封面标题关键词逐字竖排重复。
    private func verticalTextStrip(label: String) -> some View {
        VStack(spacing: 10) {
            ForEach(0..<9, id: \.self) { _ in
                VStack(spacing: 1) {
                    ForEach(Array(label.enumerated()), id: \.offset) { _, ch in
                        Text(String(ch))
                            .font(.system(size: 13, weight: .bold))
                            .foregroundColor(.white.opacity(0.75))
                            .frame(height: 15)
                    }
                }
                Spacer().frame(height: 10)
            }
        }
        .frame(width: 18)
        .frame(maxHeight: .infinity, alignment: .top)
    }

    // MARK: - 流程

    private func run() async {
        let startedAt = Date()
        let refresh = Task { () -> [SplashCover] in
            await Self.fetchWeekCoverPool()
        }
        if covers.isEmpty {
            // 最多等 2.5 秒拿封面池
            let fetched = await withTaskGroup(of: [SplashCover].self) { group in
                group.addTask { await refresh.value }
                group.addTask {
                    try? await Task.sleep(nanoseconds: 2_500_000_000)
                    return []
                }
                let first = await group.next() ?? []
                group.cancelAll()
                return first
            }
            if !fetched.isEmpty {
                Self.saveCachedCovers(fetched)
                covers = fetched.shuffled().prefix(Self.displayCount).map { $0 }
            }
        } else {
            Task {
                let fetched = await refresh.value
                if !fetched.isEmpty { Self.saveCachedCovers(fetched) }
            }
        }
        let elapsed = Date().timeIntervalSince(startedAt)
        if elapsed < 1.2 {
            try? await Task.sleep(
                nanoseconds: UInt64((1.2 - elapsed) * 1_000_000_000))
        }
        await playParticleAndFinish()
    }

    private func playParticleAndFinish() async {
        guard phase == .show, !finished else { return }
        phase = .particle
        withAnimation(.easeInOut(duration: 0.7)) { wallAlpha = 0 }
        withAnimation(.easeInOut(duration: 0.85)) {
            heroProgress = 1
            particleProgress = 1
        }
        try? await Task.sleep(nanoseconds: 850_000_000)
        finish()
    }

    private func finish() {
        guard !finished else { return }
        finished = true
        onFinished()
    }

    // MARK: - 封面池

    /// 拉取周榜前 4 页封面组成缓存池（最多 48 张）。
    private static func fetchWeekCoverPool() async -> [SplashCover] {
        await withTaskGroup(of: [SplashCover].self) { group in
            for page in 1...4 {
                group.addTask {
                    guard let result = try? await SiteAPI.shared.fetchList(
                        path: "all?sort=week", page: page) else { return [] }
                    return result.videos.compactMap { video in
                        guard let cover = video.coverURL, !cover.isEmpty
                        else { return nil }
                        return SplashCover(url: cover,
                                           label: coverLabel(video.title))
                    }
                }
            }
            var pool: [SplashCover] = []
            var seen = Set<String>()
            for await batch in group {
                for cover in batch where seen.insert(cover.url).inserted {
                    pool.append(cover)
                }
            }
            return Array(pool.prefix(poolSize))
        }
    }

    /// 从标题提取竖排文字：优先「—」后的人名/关键词，截断 6 字。
    private static func coverLabel(_ title: String) -> String {
        var cleaned = title
        if let range = cleaned.range(of: "—") {
            cleaned = String(cleaned[range.upperBound...])
        } else if let range = cleaned.range(of: "-") {
            cleaned = String(cleaned[range.upperBound...])
        }
        cleaned = cleaned.trimmingCharacters(in: .whitespaces)
        let cjk = cleaned.filter { ch in
            ch.unicodeScalars.contains {
                (0x4E00...0x9FFF).contains($0.value)
                    || (0x3040...0x30FF).contains($0.value)
            }
        }
        if cjk.count >= 2 { return String(cjk.prefix(6)) }
        if !cleaned.isEmpty { return String(cleaned.prefix(8)) }
        return "精选"
    }

    private static func loadCachedCovers() -> [SplashCover] {
        guard let data = UserDefaults.standard.data(forKey: cacheKey),
              let covers = try? JSONDecoder().decode(
                [SplashCover].self, from: data)
        else { return [] }
        return covers
    }

    private static func saveCachedCovers(_ covers: [SplashCover]) {
        if let data = try? JSONEncoder().encode(covers) {
            UserDefaults.standard.set(data, forKey: cacheKey)
        }
    }
}

/// 单张海报封面：依次浮现（每张延迟 35ms，450ms 淡入上移）。
private struct SplashCoverCell: View {
    let url: String
    let index: Int
    let width: CGFloat
    @State private var visible = false

    var body: some View {
        AsyncImage(url: URL(string: url)) { phase in
            if let image = phase.image {
                image.resizable().scaledToFill()
            } else {
                Color(white: 0.25)
            }
        }
        .frame(width: width, height: width / 0.72)
        .clipped()
        .clipShape(RoundedRectangle(cornerRadius: 10))
        .opacity(visible ? 1 : 0)
        .offset(y: visible ? 0 : 24)
        .task {
            try? await Task.sleep(
                nanoseconds: UInt64(index) * 35_000_000)
            withAnimation(.easeOut(duration: 0.45)) { visible = true }
        }
    }
}

/// 粒子消散：420 颗彩色粒子自海报墙位置向上飘散淡出（约 850ms）。
private struct ParticleDissolveView: View {
    let progress: Double

    private struct Particle {
        var x: Double
        var y: Double
        var vx: Double
        var vy: Double
        var size: Double
        var color: Color
        var delay: Double
    }

    private let particles: [Particle] = {
        let palette: [Color] = [
            Color(red: 1.0, green: 0.561, blue: 0.671),
            GlassPalette.accent,
            Color(red: 1.0, green: 0.761, blue: 0.831),
            Color(red: 0.702, green: 0.533, blue: 1.0),
            Color(red: 1.0, green: 0.8, blue: 0.502),
            .white
        ]
        return (0..<420).map { _ in
            let col = Int.random(in: 0..<4)
            return Particle(
                x: (Double(col) + Double.random(in: 0...1)) / 4,
                y: Double.random(in: 0...1),
                vx: (Double.random(in: 0...1) - 0.5) * 0.10,
                vy: -(0.18 + Double.random(in: 0...1) * 0.30),
                size: 2 + Double.random(in: 0...1) * 5,
                color: palette[Int.random(in: 0..<palette.count)],
                delay: Double.random(in: 0...1) * 0.35)
        }
    }()

    var body: some View {
        Canvas { context, size in
            for particle in particles {
                let local = min(max(
                    (progress - particle.delay) / (1 - particle.delay), 0), 1)
                if local <= 0 { continue }
                let sway = sin(local * .pi * 2 + particle.x * 10) * 0.012
                let cx = (particle.x + particle.vx * local + sway) * size.width
                let cy = (particle.y + particle.vy * local) * size.height
                let radius = particle.size * (1 - local * 0.5)
                let rect = CGRect(x: cx - radius, y: cy - radius,
                                  width: radius * 2, height: radius * 2)
                context.fill(
                    Path(ellipseIn: rect),
                    with: .color(particle.color.opacity((1 - local) * 0.95)))
            }
        }
    }
}
