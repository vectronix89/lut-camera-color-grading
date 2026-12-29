import SolarIcons
import SwiftUI

private enum StudioDestination: Hashable {
    case liveCamera
    case photo
    case video
}

struct LutGradingView: View {
    @StateObject private var lutController = StudioLutController()
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass

    var body: some View {
        NavigationStack {
            GeometryReader { geo in
                let isWide = horizontalSizeClass == .regular || geo.size.width > 640

                ZStack {
                    DarkroomTheme.bgCanvas.ignoresSafeArea()

                    ScrollView {
                        VStack(alignment: .leading, spacing: 24) {
                            studioHeader
                            if isWide {
                                wideWorkspaceGrid
                            } else {
                                compactWorkspaceLayout
                            }
                            activeLutReadoutBar
                        }
                        .padding(.horizontal, 20)
                        .padding(.top, 20)
                        .padding(.bottom, 32)
                        .frame(maxWidth: 920)
                        .frame(maxWidth: .infinity)
                    }
                }
            }
            .navigationBarTitleDisplayMode(.inline)
            .navigationDestination(for: StudioDestination.self) { destination in
                switch destination {
                case .liveCamera:
                    LiveCameraStudioView(lutController: lutController)
                case .photo:
                    PhotoGradingView(lutController: lutController)
                case .video:
                    VideoGradingView(lutController: lutController)
                }
            }
        }
        .preferredColorScheme(.dark)
        .tint(DarkroomTheme.accentAmber)
    }

    // MARK: - Studio Landing Header

    private var studioHeader: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("LUT Camera")
                .font(.largeTitle.weight(.bold))
                .foregroundStyle(DarkroomTheme.textPrimary)

            Text("Ruang color grading 3D LUT berbasis Metal. Pilih mode kerja di bawah untuk merekam langsung atau mengolah media galeri.")
                .font(.subheadline)
                .foregroundStyle(DarkroomTheme.textSecondary)
                .fixedSize(horizontal: false, vertical: true)
        }
    }

    // MARK: - Compact Layout (Featured Live Camera + 2-Column Photo / Video)

    private var compactWorkspaceLayout: some View {
        VStack(spacing: 14) {
            NavigationLink(value: StudioDestination.liveCamera) {
                featuredLiveCameraTile
            }
            .buttonStyle(DarkroomTileButtonStyle())

            HStack(spacing: 12) {
                NavigationLink(value: StudioDestination.photo) {
                    secondaryWorkspaceTile(
                        title: "Gambar",
                        subtitle: "Muat foto, atur LUT & intensitas, lalu simpan.",
                        icon: .galleryLinear
                    )
                }
                .buttonStyle(DarkroomTileButtonStyle())

                NavigationLink(value: StudioDestination.video) {
                    secondaryWorkspaceTile(
                        title: "Video",
                        subtitle: "Pratinjau timeline LUT dan ekspor .mp4.",
                        icon: .videoLibraryLinear
                    )
                }
                .buttonStyle(DarkroomTileButtonStyle())
            }
        }
    }

    // MARK: - Wide Layout (Landscape / iPad Reflow)

    private var wideWorkspaceGrid: some View {
        HStack(alignment: .top, spacing: 14) {
            NavigationLink(value: StudioDestination.liveCamera) {
                featuredLiveCameraTile
                    .frame(maxHeight: .infinity)
            }
            .buttonStyle(DarkroomTileButtonStyle())
            .frame(maxWidth: .infinity)

            NavigationLink(value: StudioDestination.photo) {
                secondaryWorkspaceTile(
                    title: "Gambar",
                    subtitle: "Muat foto dari galeri, bandingkan sebelum/sesudah, lalu simpan.",
                    icon: .galleryLinear
                )
                .frame(maxHeight: .infinity)
            }
            .buttonStyle(DarkroomTileButtonStyle())
            .frame(maxWidth: .infinity)

            NavigationLink(value: StudioDestination.video) {
                secondaryWorkspaceTile(
                    title: "Video",
                    subtitle: "Muat video galeri, geser timeline dengan LUT aktif, lalu ekspor .mp4.",
                    icon: .videoLibraryLinear
                )
                .frame(maxHeight: .infinity)
            }
            .buttonStyle(DarkroomTileButtonStyle())
            .frame(maxWidth: .infinity)
        }
    }

    // MARK: - 3 Studio Mode Tiles

    private var featuredLiveCameraTile: some View {
        VStack(alignment: .leading, spacing: 16) {
            HStack(alignment: .center) {
                StudioIcon(icon: .cameraLinear, size: 30, color: DarkroomTheme.accentAmber, strokeWidth: 1.75)

                Spacer()

                StudioIcon(icon: .altArrowRightLinear, size: 18, color: DarkroomTheme.accentAmber, strokeWidth: 1.8)
            }

            VStack(alignment: .leading, spacing: 6) {
                Text("Live Camera")
                    .font(.title3.weight(.semibold))
                    .foregroundStyle(DarkroomTheme.textPrimary)

                Text("Kamera layar penuh portrait/landscape dengan mode Foto, Video (720p hingga 8K), LUT .cube lokal, dan simpan ke Galeri.")
                    .font(.footnote)
                    .foregroundStyle(DarkroomTheme.textSecondary)
                    .multilineTextAlignment(.leading)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
        .padding(18)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(DarkroomTheme.bgSurface)
        .clipShape(RoundedRectangle(cornerRadius: DarkroomTheme.cardRadius))
        .overlay(
            RoundedRectangle(cornerRadius: DarkroomTheme.cardRadius)
                .stroke(DarkroomTheme.accentAmber, lineWidth: 1.5)
        )
        .accessibilityElement(children: .combine)
    }

    private func secondaryWorkspaceTile(
        title: String,
        subtitle: String,
        icon: SolarIcon
    ) -> some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack(alignment: .center) {
                StudioIcon(icon: icon, size: 26, color: DarkroomTheme.accentAmber, strokeWidth: 1.7)

                Spacer()

                StudioIcon(icon: .altArrowRightLinear, size: 16, color: DarkroomTheme.textSecondary, strokeWidth: 1.7)
            }

            VStack(alignment: .leading, spacing: 5) {
                Text(title)
                    .font(.headline.weight(.semibold))
                    .foregroundStyle(DarkroomTheme.textPrimary)

                Text(subtitle)
                    .font(.caption)
                    .foregroundStyle(DarkroomTheme.textSecondary)
                    .multilineTextAlignment(.leading)
                    .fixedSize(horizontal: false, vertical: true)
            }

            Spacer(minLength: 0)
        }
        .padding(16)
        .frame(maxWidth: .infinity, minHeight: 148, alignment: .topLeading)
        .background(DarkroomTheme.bgSurface)
        .clipShape(RoundedRectangle(cornerRadius: DarkroomTheme.cardRadius))
        .overlay(
            RoundedRectangle(cornerRadius: DarkroomTheme.cardRadius)
                .stroke(DarkroomTheme.borderStrong, lineWidth: 1)
        )
        .accessibilityElement(children: .combine)
    }

    // MARK: - Calibrated Readout Bar (Identity Motif)

    private var activeLutReadoutBar: some View {
        HStack(spacing: 12) {
            VStack(alignment: .leading, spacing: 3) {
                Text("Profil LUT Siap Pakai")
                    .font(.caption.weight(.medium))
                    .foregroundStyle(DarkroomTheme.textSecondary)
                Text(lutController.readoutSummary)
                    .font(.subheadline.monospacedDigit().weight(.semibold))
                    .foregroundStyle(DarkroomTheme.textPrimary)
                    .lineLimit(1)
            }
            Spacer()
            Text("Metal GPU")
                .font(.caption.monospacedDigit().weight(.medium))
                .foregroundStyle(DarkroomTheme.accentAmber)
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 14)
        .background(DarkroomTheme.bgSurface)
        .clipShape(RoundedRectangle(cornerRadius: DarkroomTheme.cardRadius))
        .overlay(
            RoundedRectangle(cornerRadius: DarkroomTheme.cardRadius)
                .stroke(DarkroomTheme.borderSubtle, lineWidth: 1)
        )
    }
}

private struct DarkroomTileButtonStyle: ButtonStyle {
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .opacity(configuration.isPressed ? 0.84 : 1.0)
            .scaleEffect(!reduceMotion && configuration.isPressed ? 0.985 : 1.0)
            .animation(reduceMotion ? nil : .easeOut(duration: 0.12), value: configuration.isPressed)
    }
}
