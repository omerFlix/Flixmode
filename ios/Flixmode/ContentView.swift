import SwiftUI
import UIKit

private enum FlixTheme {
    static let background = Color.black
    static let surface = Color(red: 0.09, green: 0.09, blue: 0.10)
    static let muted = Color.white.opacity(0.58)
    static let accent = Color(red: 0.82, green: 0.30, blue: 0.96)
}

struct ContentView: View {
    @State private var selectedMood = "Keyifli"
    @State private var selectedTab = "Ana sayfa"

    private let moods = ["Enerjik", "Keyifli", "Antrenman", "Odaklanma"]
    private let mixes: [(String, String, String)] = [
        ("Her Nerdeysen", "Ati242", "music.note"),
        ("Sebebi Var", "BLOK3", "waveform"),
        ("hola hola", "ASLAR, Lessio, Astral", "sun.max.fill"),
        ("LOCADA 4 MODEL", "Era7capone, MODİE, KERO", "headphones")
    ]

    var body: some View {
        ZStack(alignment: .bottom) {
            FlixTheme.background.ignoresSafeArea()
            ScrollView(showsIndicators: false) {
                VStack(alignment: .leading, spacing: 28) {
                    sourceLine
                    brandHeader
                    moodPicker
                    mixesSection
                    favoritesSection
                    Color.clear.frame(height: 150)
                }
                .padding(.top, 12)
            }
            .safeAreaInset(edge: .bottom, spacing: 0) {
                Color.clear.frame(height: 84)
            }
            bottomChrome
        }
        .tint(FlixTheme.accent)
    }

    private var sourceLine: some View {
        HStack(spacing: 8) {
            Image(systemName: "play.rectangle")
            Text("YouTube Music")
            Text("•")
            Text("iOS BETA").foregroundStyle(FlixTheme.accent)
            Spacer()
            Image(systemName: "arrow.left.arrow.right")
        }
        .font(.system(size: 13, weight: .medium, design: .rounded))
        .foregroundStyle(FlixTheme.muted)
        .padding(.horizontal, 22)
    }

    private var brandHeader: some View {
        HStack(spacing: 13) {
            BrandLogo()
                .frame(width: 66, height: 66)
                .clipShape(RoundedRectangle(cornerRadius: 19, style: .continuous))
            Text("FLIXMODE")
                .font(.system(size: 27, weight: .light, design: .rounded))
                .tracking(3.2)
                .lineLimit(1)
                .minimumScaleFactor(0.7)
            Text("BETA")
                .font(.system(size: 9, weight: .heavy, design: .rounded))
                .tracking(1.1)
                .foregroundStyle(FlixTheme.accent)
                .padding(.horizontal, 7)
                .padding(.vertical, 5)
                .background(FlixTheme.accent.opacity(0.13), in: Capsule())
            Spacer(minLength: 0)
            Image(systemName: "person.crop.circle.fill")
                .font(.system(size: 42))
                .foregroundStyle(.white.opacity(0.75))
        }
        .padding(.horizontal, 22)
    }

    private var moodPicker: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 10) {
                ForEach(moods, id: \.self) { mood in
                    Button {
                        selectedMood = mood
                    } label: {
                        Text(mood)
                            .font(.system(size: 15, weight: .semibold, design: .rounded))
                            .foregroundStyle(.white)
                            .padding(.horizontal, 18)
                            .padding(.vertical, 12)
                            .background(selectedMood == mood ? FlixTheme.accent.opacity(0.24) : FlixTheme.surface, in: Capsule())
                            .overlay(Capsule().stroke(selectedMood == mood ? FlixTheme.accent.opacity(0.7) : .white.opacity(0.06), lineWidth: 1))
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.horizontal, 22)
        }
    }

    private var mixesSection: some View {
        VStack(alignment: .leading, spacing: 18) {
            Text("Şarkı mix'leri")
                .font(.system(size: 29, weight: .bold, design: .rounded))
                .foregroundStyle(.white)
            ForEach(mixes, id: \.0) { item in
                HStack(spacing: 15) {
                    RoundedRectangle(cornerRadius: 13, style: .continuous)
                        .fill(LinearGradient(colors: [FlixTheme.accent.opacity(0.65), Color.blue.opacity(0.25), FlixTheme.surface], startPoint: .topLeading, endPoint: .bottomTrailing))
                        .frame(width: 76, height: 76)
                        .overlay(Image(systemName: item.2).font(.system(size: 25, weight: .medium)).foregroundStyle(.white.opacity(0.9)))
                    VStack(alignment: .leading, spacing: 4) {
                        Text(item.0).font(.system(size: 17, weight: .semibold, design: .rounded)).foregroundStyle(.white)
                        Text(item.1).font(.system(size: 14, weight: .medium, design: .rounded)).foregroundStyle(FlixTheme.muted)
                    }
                    Spacer()
                    Image(systemName: "ellipsis").foregroundStyle(FlixTheme.muted)
                }
            }
        }
        .padding(.horizontal, 22)
    }

    private var favoritesSection: some View {
        VStack(alignment: .leading, spacing: 15) {
            Text("Unutulan Favoriler")
                .font(.system(size: 28, weight: .bold, design: .rounded))
                .foregroundStyle(.white)
            RoundedRectangle(cornerRadius: 20, style: .continuous)
                .fill(LinearGradient(colors: [FlixTheme.surface, FlixTheme.accent.opacity(0.35), .blue.opacity(0.22)], startPoint: .topLeading, endPoint: .bottomTrailing))
                .frame(height: 128)
                .overlay(alignment: .leading) {
                    VStack(alignment: .leading, spacing: 8) {
                        Text("FLIXMODE iOS BETA")
                            .font(.system(size: 12, weight: .bold, design: .rounded))
                            .tracking(1.5)
                        Text("Müzik deneyimi burada başlıyor.")
                            .font(.system(size: 15, weight: .medium, design: .rounded))
                    }
                    .padding(18)
                }
        }
        .padding(.horizontal, 22)
    }

    private var bottomChrome: some View {
        VStack(spacing: 8) {
            HStack(spacing: 0) {
                tab("Ana sayfa", "house.fill")
                tab("Yeni", "square.grid.2x2.fill")
                tab("Radyo", "dot.radiowaves.left.and.right")
                tab("Kitaplık", "music.note")
                tab("Ara", "magnifyingglass")
            }
            .padding(.vertical, 12)
            .background(.ultraThinMaterial, in: Capsule())
            .overlay(Capsule().stroke(.white.opacity(0.13), lineWidth: 1))
        }
        .padding(.horizontal, 14)
        .padding(.bottom, 5)
        .background(LinearGradient(colors: [.clear, .black.opacity(0.88)], startPoint: .top, endPoint: .bottom))
    }

    private func tab(_ title: String, _ symbol: String) -> some View {
        Button {
            selectedTab = title
        } label: {
            VStack(spacing: 5) {
                Image(systemName: symbol).font(.system(size: 21, weight: .semibold))
                Text(title).font(.system(size: 10, weight: .medium, design: .rounded))
            }
            .foregroundStyle(selectedTab == title ? .white : FlixTheme.muted)
            .frame(maxWidth: .infinity)
        }
        .buttonStyle(.plain)
    }
}

private struct BrandLogo: View {
    var body: some View {
        Group {
            if let url = Bundle.main.url(forResource: "flixmode-logo", withExtension: "webp"),
               let data = try? Data(contentsOf: url),
               let image = UIImage(data: data) {
                Image(uiImage: image).resizable().scaledToFit()
            } else {
                ZStack {
                    RoundedRectangle(cornerRadius: 19).fill(FlixTheme.surface)
                    Text("F").font(.system(size: 39, weight: .bold, design: .rounded)).foregroundStyle(FlixTheme.accent)
                }
            }
        }
        .accessibilityLabel("Flixmode logo")
    }
}
