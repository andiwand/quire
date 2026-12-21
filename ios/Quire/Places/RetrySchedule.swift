import Foundation

/// When a failed upload is tried again (spec/places.md): after 30 s, 2 min, 10 min, then every hour.
/// A network that comes back starts the next try at once.
enum RetrySchedule {
    /// How often a server may answer but not take the file (the folder gone and not made again,
    /// the server full, another answer) before the upload stops and Home says why. No network, a
    /// timeout or a 5xx is tried again without end: they pass by themselves.
    static let maxRefusals = 5

    /// True if the upload stops after `refusals` answers that did not take the file.
    static func givesUp(refusals: Int) -> Bool { refusals >= maxRefusals }

    static func delay(afterFailures failures: Int) -> TimeInterval {
        switch failures {
        case ...1: 30
        case 2: 2 * 60
        case 3: 10 * 60
        default: 60 * 60
        }
    }
}
