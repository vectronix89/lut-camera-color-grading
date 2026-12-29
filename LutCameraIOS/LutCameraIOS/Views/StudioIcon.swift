import SolarIcons
import SwiftUI

/// Wrapper around `godwin159/icons-d2` (`SolarIcons`) supporting both static vector icons
/// and reduced-motion-safe micro-animations inspired by `@icons-d2/animated`.
struct StudioIcon: View {
    let icon: SolarIcon
    var size: CGFloat = 22
    var color: Color? = nil
    var strokeWidth: CGFloat = 1.65
    var label: String? = nil

    var body: some View {
        SolarIconView(
            icon,
            size: size,
            color: color,
            strokeWidth: strokeWidth,
            label: label
        )
    }
}

/// Animated settings gear matching `@icons-d2/animated` `settings-linear` Turn motion.
struct AnimatedGearIcon: View {
    let isOpen: Bool
    var size: CGFloat = 24
    var color: Color = DarkroomTheme.textPrimary
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        SolarIconView(.settingsLinear, size: size, color: color, strokeWidth: 1.75)
            .rotationEffect(.degrees(isOpen ? 90 : 0))
            .animation(
                reduceMotion ? nil : .spring(response: 0.34, dampingFraction: 0.72),
                value: isOpen
            )
    }
}

/// Animated camera flip icon matching `@icons-d2/animated` Spin motion.
struct AnimatedCameraRotateIcon: View {
    let spinCount: Int
    var size: CGFloat = 22
    var color: Color = DarkroomTheme.textPrimary
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        SolarIconView(.cameraRotateLinear, size: size, color: color, strokeWidth: 1.7)
            .rotationEffect(.degrees(Double(spinCount) * 180))
            .animation(
                reduceMotion ? nil : .easeInOut(duration: 0.36),
                value: spinCount
            )
    }
}

/// Animated download icon matching `@icons-d2/animated` Download nudge motion.
struct AnimatedDownloadIcon: View {
    let triggerCount: Int
    var size: CGFloat = 20
    var color: Color = DarkroomTheme.accentInk
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var nudged = false

    var body: some View {
        SolarIconView(.downloadMinimalisticLinear, size: size, color: color, strokeWidth: 1.8)
            .offset(y: nudged ? 2.5 : 0)
            .onChange(of: triggerCount) { _ in
                guard !reduceMotion else { return }
                withAnimation(.easeOut(duration: 0.14)) {
                    nudged = true
                }
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.16) {
                    withAnimation(.easeInOut(duration: 0.16)) {
                        nudged = false
                    }
                }
            }
    }
}
