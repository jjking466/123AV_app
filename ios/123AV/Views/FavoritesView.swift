import SwiftUI

/// 本地收藏列表。
struct FavoritesView: View {
    @EnvironmentObject private var favorites: FavoritesStore

    private let columns = [GridItem(.flexible(), spacing: 12),
                           GridItem(.flexible(), spacing: 12)]

    var body: some View {
        VStack(spacing: 0) {
            AndroidHeader(titleMain: "收", titleAccent: "藏") { EmptyView() }
            Group {
            if favorites.items.isEmpty {
                VStack(spacing: 12) {
                    Image(systemName: "heart")
                        .font(.system(size: 40))
                        .foregroundColor(.secondary)
                    Text("还没有收藏，去详情页点爱心添加吧")
                        .foregroundColor(.secondary)
                        .multilineTextAlignment(.center)
                }
                .padding(32)
                .glassCard(cornerRadius: 28)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .padding(.horizontal, 24)
            } else {
                ScrollView {
                    LazyVGrid(columns: columns, spacing: 12) {
                        ForEach(favorites.items) { item in
                            NavigationLink(destination: destination(for: item)) {
                                VideoCardView(item: item)
                            }
                            .buttonStyle(.plain)
                            .contextMenu {
                                Button(role: .destructive) {
                                    favorites.remove(item)
                                } label: {
                                    Label("取消收藏", systemImage: "heart.slash")
                                }
                            }
                        }
                    }
                    .padding(.horizontal, 16)
                    .padding(.top, 16)
                    Spacer().frame(height: 96)
                }
            }
            }
        }
        .glassPageBackground()
        .navigationTitle("收藏")
    }

    @ViewBuilder
    private func destination(for item: VideoItem) -> some View {
        if item.siteId == "123av_com" {
            VideoDetailView(item: item)
        } else {
            ExtDetailView(item: item, config: SiteCatalog.config(for: item.siteId))
        }
    }
}
