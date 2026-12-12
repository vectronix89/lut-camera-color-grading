import Foundation

enum BundledLutProvider {
    static func eternaCubeURL(bundle: Bundle = .main) -> URL? {
        bundle.url(forResource: "eterna_sample_33", withExtension: "cube", subdirectory: "SampleLuts")
            ?? bundle.url(forResource: "eterna_sample_33", withExtension: "cube")
    }
}
