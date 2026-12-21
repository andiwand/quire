import Foundation

/// When a failed upload is tried again (spec/places.md): after 30 s, 2 min, 10 min, then every hour.
/// A network that comes back starts the next try at once.
enum RetrySchedule {
    static func delay(afterFailures failures: Int) -> TimeInterval {
        switch failures {
        case ...1: 30
        case 2: 2 * 60
        case 3: 10 * 60
        default: 60 * 60
        }
    }
}
