import SwiftUI

struct LutGradingView: View {
    @State private var intensity: Double = 0.85
    @State private var selectedPreset: String = "Eterna Cinema"
    @State private var statusMessage: String = "Siap memilih preset atau file .cube"

    var body: some View {
        VStack(spacing: 16) {
            Text("LUT Color Grading (iOS 16+)")
                .font(.headline)

            RoundedRectangle(cornerRadius: 16)
                .fill(Color.gray.opacity(0.15))
                .frame(height: 220)
                .overlay {
                    Text(statusMessage)
                        .font(.subheadline)
                        .multilineTextAlignment(.center)
                        .padding()
                }

            VStack(alignment: .leading) {
                HStack {
                    Text("LUT Intensity")
                    Spacer()
                    Text(String(format: "%.2f", intensity))
                }
                Slider(value: $intensity, in: 0.0...1.0, step: 0.01)
            }
            .padding(.horizontal)

            HStack {
                ForEach(["Original", "Eterna Cinema"], id: \.self) { preset in
                    Button(preset) {
                        selectedPreset = preset
                        statusMessage = "Preset aktif: \(preset)"
                    }
                    .buttonStyle(.borderedProminent)
                }
            }
        }
        .padding()
    }
}
