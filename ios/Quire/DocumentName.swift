import Foundation

/// The file name of a scan: the date of the scan, then what it is about (PLAN.md, "Name").
/// The same rule is in android/app/src/main/kotlin/at/stefl/quire/DocumentName.kt.
enum DocumentName {
    static func make(date: Date, title: String? = nil, calendar: Calendar = .current) -> String {
        let parts = calendar.dateComponents([.year, .month, .day], from: date)
        let day = String(format: "%04d-%02d-%02d", parts.year!, parts.month!, parts.day!)
        let words = (title ?? "").split(whereSeparator: \.isWhitespace).joined(separator: " ")
        return "\(day) \(words.isEmpty ? "Scan" : words)"
    }
}
