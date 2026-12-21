import Foundation

/// The file name of a document (spec/names.md): `<date> <words>.pdf`. The same rules are in the
/// Android app, with the same test cases.
enum DocumentName {
    /// The longest name before `.pdf`.
    static let maxLength = 120

    /// The suggested name without `.pdf`: the day of the scan and up to 5 words from the text of
    /// the first page, or "Scan".
    static func suggest(date: Date, lines: [TextLine]?, calendar: Calendar = .current) -> String {
        let words = lines.map(words(from:)) ?? []
        return clean("\(day(of: date, calendar: calendar)) \(words.isEmpty ? "Scan" : words.joined(separator: " "))")
    }

    /// `YYYY-MM-DD` in the calendar's time zone.
    static func day(of date: Date, calendar: Calendar = .current) -> String {
        let parts = calendar.dateComponents([.year, .month, .day], from: date)
        return String(format: "%04d-%02d-%02d", parts.year ?? 0, parts.month ?? 0, parts.day ?? 0)
    }

    /// Makes a name the user typed safe for every file system: the characters `/ \ : * ? " < > |`
    /// and control characters become a space, runs of spaces one, and at most 120 characters.
    static func clean(_ name: String) -> String {
        var name = name.trimmingCharacters(in: .whitespacesAndNewlines)
        if name.lowercased().hasSuffix(".pdf") { name.removeLast(4) }
        let forbidden = CharacterSet(charactersIn: "/\\:*?\"<>|").union(.controlCharacters).union(.newlines)
        let spaced = String(String.UnicodeScalarView(name.unicodeScalars.map { forbidden.contains($0) ? " " : $0 }))
        let single = spaced.split(whereSeparator: { $0 == " " || $0 == "\t" }).joined(separator: " ")
        return String(single.prefix(maxLength)).trimmingCharacters(in: .whitespaces)
    }

    /// The name with ` 2`, ` 3`… before `.pdf` for the n-th try (n = 1 is the name itself).
    static func numbered(_ name: String, _ n: Int) -> String {
        n <= 1 ? "\(name).pdf" : "\(name) \(n).pdf"
    }

    // MARK: - The words from the text

    /// Up to 5 words from the recognised lines of the first page (spec/names.md, steps 1–6).
    static func words(from lines: [TextLine]) -> [String] {
        // 1 and 2: the upper 60 %, at least 3 letters, no noise.
        let candidates = lines.filter { line in
            line.box.minY < 0.6 && line.text.filter(\.isLetter).count >= 3 && !isNoise(line.text)
        }
        // 3: the tallest wins; the upper quarter gets a bonus.
        func score(_ line: TextLine) -> Double { line.box.height * (line.box.minY < 0.25 ? 1.2 : 1) }
        let ranked = candidates.sorted { score($0) > score($1) }
        guard let best = ranked.first else { return [] }
        var chosen = [best]
        // 4: a short best line gets the next best line near it. spec/names.md says "fewer than 2
        // words", but its own example ("Wien Energie" + "Rechnung") needs fewer than 3.
        if cleanWords(best.text).count < 3,
            let next = ranked.dropFirst().first(where: { abs($0.box.minY - best.box.minY) <= 2 * best.box.height })
        {
            chosen.append(next)
            chosen.sort { $0.box.minY < $1.box.minY }
        }
        // 5 and 6.
        return Array(chosen.flatMap { cleanWords($0.text) }.prefix(5))
    }

    /// Step 5: letters, digits, `-` and `&`; no single characters except digits; capitals tamed.
    static func cleanWords(_ text: String) -> [String] {
        text.split(whereSeparator: \.isWhitespace).compactMap { raw in
            var word = String(raw.filter { $0.isLetter || $0.isNumber || $0 == "-" || $0 == "&" })
            while let last = word.last, last == "-" || last == "&" { word.removeLast() }
            while let first = word.first, first == "-" { word.removeFirst() }
            guard !word.isEmpty else { return nil }
            if word.count == 1 && !word.allSatisfy(\.isNumber) { return nil }
            let letters = word.filter(\.isLetter)
            if letters.count > 3 && letters.allSatisfy(\.isUppercase) {
                word = word.prefix(1) + word.dropFirst().lowercased()
            }
            return word
        }
    }

    /// Step 2: more digits than letters, an e-mail or web address, a phone number, an IBAN, a date alone.
    static func isNoise(_ text: String) -> Bool {
        let digits = text.filter(\.isNumber).count
        let letters = text.filter(\.isLetter).count
        if digits > letters { return true }
        let lower = text.lowercased()
        let patterns = [
            #"[\w.+-]+@[\w-]+\.[\w.-]+"#,  // e-mail
            #"(https?://|www\.)\S+|\b[\w-]+\.(com|org|net|at|de|ch|eu|io|gv\.at)\b"#,  // web
            #"^\s*(tel|telefon|phone|fax|mobil)\b"#,  // phone
            #"\+?\d[\d\s/()-]{6,}\d"#,  // a phone number inside text
            #"\b[a-z]{2}\d{2}(\s?[a-z0-9]{4}){3,}"#,  // IBAN
        ]
        if patterns.contains(where: { lower.range(of: $0, options: .regularExpression) != nil }) { return true }
        return isDateAlone(lower)
    }

    private static let months: Set<String> = [
        "jan", "january", "januar", "jänner", "jaenner", "feb", "february", "februar", "mar", "march", "mär",
        "märz", "maerz", "apr", "april", "may", "mai", "jun", "june", "juni", "jul", "july", "juli", "aug",
        "august", "sep", "sept", "september", "oct", "october", "okt", "oktober", "nov", "november", "dec",
        "december", "dez", "dezember",
    ]

    /// A line made only of a date: numbers, month names and their punctuation, maybe with a place
    /// before it ("Wien, 21. Dezember 2026" is still a date alone; "am" and "on" may come before).
    private static func isDateAlone(_ lower: String) -> Bool {
        let words = lower.split(whereSeparator: { $0.isWhitespace || $0 == "," })
        guard words.contains(where: { $0.contains(where: \.isNumber) }) else { return false }
        let fillers: Set<String> = ["am", "on", "the", "den", "vom", "of", "datum", "date"]
        let rest = words.map { $0.trimmingCharacters(in: .punctuationCharacters) }.filter { word in
            !(word.isEmpty || word.allSatisfy { $0.isNumber || ".-/".contains($0) } || months.contains(word)
                || fillers.contains(word) || word.hasSuffix("th") && word.dropLast(2).allSatisfy(\.isNumber))
        }
        if rest.isEmpty { return true }
        // A place in front of the date, before a comma.
        let placeFirst = lower.split(separator: ",", maxSplits: 1).first.map { !$0.contains(where: \.isNumber) } ?? false
        return rest.count == 1 && lower.contains(",") && placeFirst
    }
}
