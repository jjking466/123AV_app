import AVFoundation
import AVKit
import SwiftUI

/// 原生播放器：带 UA + Referer 播放 m3u8/mp4；播放失败回调上层自动换源/跨源。
struct StreamPlayerView: View {
    let streamURL: String
    let referer: String
    var onFailure: () -> Void = {}

    @State private var player: AVPlayer?
    @State private var statusObservation: NSKeyValueObservation?
    @State private var failed = false

    var body: some View {
        Group {
            if let player = player {
                VideoPlayer(player: player)
            } else {
                Color.black
            }
        }
        .onAppear { setup() }
        .onDisappear {
            player?.pause()
            statusObservation?.invalidate()
        }
        .onChange(of: streamURL) { _ in
            failed = false
            setup()
        }
    }

    private func setup() {
        guard let url = URL(string: streamURL) else {
            AppLog.error("Player", "播放地址无效 \(streamURL)")
            onFailure()
            return
        }
        AppLog.info("Player", "开始播放 \(streamURL) referer=\(referer)")
        // m3u8 与分片必须带 Referer 与 UA，否则部分站返回 403。
        let asset = AVURLAsset(url: url, options: [
            "AVURLAssetHTTPHeaderFieldsKey": [
                "User-Agent": ExtAPI.ua,
                "Referer": referer
            ]
        ])
        let item = AVPlayerItem(asset: asset)
        statusObservation?.invalidate()
        statusObservation = item.observe(\.status, options: [.new]) { observed, _ in
            if observed.status == .failed {
                if let error = observed.error {
                    AppLog.error("Player", streamURL, error)
                } else {
                    AppLog.error("Player", "播放失败（无错误信息）\(streamURL)")
                }
                DispatchQueue.main.async {
                    if !failed {
                        failed = true
                        onFailure()
                    }
                }
            }
        }
        if let player = player {
            player.replaceCurrentItem(with: item)
        } else {
            player = AVPlayer(playerItem: item)
        }
        player?.play()
    }
}
