import Foundation

/// The light on the paper (spec/looks.md): how bright and what colour the bare paper is at each
/// place of a page. Dividing the page by it makes the paper the same white everywhere and on every
/// page, whatever the light in the room, the shadows and the white balance of the camera were.
///
/// The paper of each cell of a grid is its brightest pixels. Cells that are not paper (a picture,
/// a coloured box) are found against a smooth fit of the light over the page and get the fit
/// instead. Plain Swift, on a small copy of the page; the Android app does the same
/// (PaperLight.kt).
struct PaperLight: Sendable {
    /// The long side of the small copy that is looked at.
    static let side = 512
    /// The paper becomes white from this grey on, after dividing.
    static let white: Float = 0.94

    private static let cells: Float = 32
    private static let brightest: Float = 0.95
    private static let darker: Float = 0.6
    private static let colour: Float = 0.05
    private static let maxBlack: Float = 0.25
    /// The paper is never taken darker than this: a fold or a dark edge is not lit up more.
    private static let darkestPaper: Float = 0.15
    private static let weights: [Float] = [0.299, 0.587, 0.114]

    /// The cells across and down.
    let columns: Int
    let rows: Int
    /// The paper of each cell, row by row, as r, g, b in 0...1.
    let paper: [Float]
    /// The grey of the darkest ink after dividing (the levels), 0...1.
    private(set) var black: Float = 0

    /// The light of a page of `width` × `height` pixels, `rgb` three floats (0...1) each.
    init(rgb: [Float], width: Int, height: Int) {
        precondition(rgb.count == width * height * 3)
        let cell = max(4, Int((Float(max(width, height)) / Self.cells).rounded()))
        columns = (width + cell - 1) / cell
        rows = (height + cell - 1) / cell
        var cells = [Float](repeating: 0, count: columns * rows * 3)
        for row in 0..<rows {
            for column in 0..<columns {
                let xs = column * cell..<min(width, column * cell + cell)
                let ys = row * cell..<min(height, row * cell + cell)
                var greys: [Float] = []
                greys.reserveCapacity(cell * cell)
                for y in ys { for x in xs { greys.append(Self.grey(rgb, y * width + x)) } }
                greys.sort()
                let limit = greys[min(greys.count - 1, Int(Float(greys.count) * Self.brightest))]
                var sum: [Float] = [0, 0, 0]
                var n: Float = 0
                for y in ys {
                    for x in xs where Self.grey(rgb, y * width + x) >= limit {
                        let i = (y * width + x) * 3
                        for k in 0..<3 { sum[k] += rgb[i + k] }
                        n += 1
                    }
                }
                for k in 0..<3 { cells[(row * columns + column) * 3 + k] = sum[k] / n }
            }
        }
        paper = Self.smooth(Self.paperOf(cells, columns: columns, rows: rows), columns: columns, rows: rows)
            .map { max($0, Self.darkestPaper) }
        black = blackPoint(rgb, width: width, height: height)
    }

    /// The paper at a point of the page (fractions 0...1 from the top left), channel `k`: between
    /// the centres of the cells it is interpolated, as a resize of the grid does.
    func paperAt(x: Float, y: Float, k: Int) -> Float {
        let gx = min(max(x * Float(columns) - 0.5, 0), Float(columns - 1))
        let gy = min(max(y * Float(rows) - 0.5, 0), Float(rows - 1))
        let x0 = Int(gx), y0 = Int(gy)
        let x1 = min(x0 + 1, columns - 1), y1 = min(y0 + 1, rows - 1)
        let fx = gx - Float(x0), fy = gy - Float(y0)
        func at(_ c: Int, _ r: Int) -> Float { paper[(r * columns + c) * 3 + k] }
        let top = at(x0, y0) + (at(x1, y0) - at(x0, y0)) * fx
        let bottom = at(x0, y1) + (at(x1, y1) - at(x0, y1)) * fx
        return top + (bottom - top) * fy
    }

    /// A value of channel `k` at a point made even: divided by the paper, then the levels.
    func even(_ value: Float, x: Float, y: Float, k: Int) -> Float {
        min(max((value / paperAt(x: x, y: y, k: k) - black) / (Self.white - black), 0), 1)
    }

    /// The grey that becomes black: the darkest 1 % of the page after dividing.
    private func blackPoint(_ rgb: [Float], width: Int, height: Int) -> Float {
        let bins = 1024
        var counts = [Int](repeating: 0, count: bins)
        for y in 0..<height {
            for x in 0..<width {
                let i = y * width + x
                let fx = (Float(x) + 0.5) / Float(width), fy = (Float(y) + 0.5) / Float(height)
                var grey: Float = 0
                for k in 0..<3 { grey += Self.weights[k] * rgb[i * 3 + k] / paperAt(x: fx, y: fy, k: k) }
                counts[Int(min(1, grey) * Float(bins - 1))] += 1
            }
        }
        let limit = width * height / 100
        var sum = 0
        for bin in 0..<bins {
            sum += counts[bin]
            if sum > limit { return min(Self.maxBlack, Float(bin) / Float(bins - 1)) }
        }
        return Self.maxBlack
    }

    private static func grey(_ rgb: [Float], _ i: Int) -> Float {
        0.299 * rgb[i * 3] + 0.587 * rgb[i * 3 + 1] + 0.114 * rgb[i * 3 + 2]
    }

    /// The cells that are paper keep their own light; the others get the fit.
    private static func paperOf(_ cells: [Float], columns: Int, rows: Int) -> [Float] {
        let count = columns * rows
        var isPaper = [Bool](repeating: true, count: count)
        var fitted: [Float]?
        for _ in 0..<3 {
            guard let next = fit(cells, columns: columns, rows: rows, isPaper: isPaper) else { break }
            fitted = next
            for i in 0..<count { isPaper[i] = looksLikePaper(cells, next, i) }
        }
        guard let smooth = fitted else { return cells }
        return (0..<count * 3).map { isPaper[$0 / 3] ? cells[$0] : smooth[$0] }
    }

    private static func looksLikePaper(_ cells: [Float], _ fit: [Float], _ i: Int) -> Bool {
        let cellSum = cells[i * 3] + cells[i * 3 + 1] + cells[i * 3 + 2]
        let fitSum = fit[i * 3] + fit[i * 3 + 1] + fit[i * 3 + 2]
        if fitSum <= 0 || cellSum < darker * fitSum { return false }
        for k in 0..<3 where abs(cells[i * 3 + k] / cellSum - fit[i * 3 + k] / fitSum) > colour { return false }
        return true
    }

    /// A smooth light over the page: per channel a quadratic in x and y, fitted to the cells that
    /// are paper by least squares. Nil if too few cells are paper.
    private static func fit(_ cells: [Float], columns: Int, rows: Int, isPaper: [Bool]) -> [Float]? {
        let terms = 6
        func basis(_ column: Int, _ row: Int) -> [Double] {
            let u = columns > 1 ? Double(column) * 2 / Double(columns - 1) - 1 : 0
            let v = rows > 1 ? Double(row) * 2 / Double(rows - 1) - 1 : 0
            return [1, u, v, u * u, u * v, v * v]
        }
        guard isPaper.filter({ $0 }).count >= terms * 2 else { return nil }
        var a = [[Double]](repeating: [Double](repeating: 0, count: terms), count: terms)
        var b = [[Double]](repeating: [Double](repeating: 0, count: terms), count: 3)
        for row in 0..<rows {
            for column in 0..<columns where isPaper[row * columns + column] {
                let f = basis(column, row)
                let i = row * columns + column
                for p in 0..<terms {
                    for q in 0..<terms { a[p][q] += f[p] * f[q] }
                    for k in 0..<3 { b[k][p] += f[p] * Double(cells[i * 3 + k]) }
                }
            }
        }
        var weights: [[Double]] = []
        for k in 0..<3 {
            guard let w = solve(a, b[k]) else { return nil }
            weights.append(w)
        }
        var out = [Float](repeating: 0, count: columns * rows * 3)
        for row in 0..<rows {
            for column in 0..<columns {
                let f = basis(column, row)
                for k in 0..<3 {
                    out[(row * columns + column) * 3 + k] = Float(zip(f, weights[k]).reduce(0) { $0 + $1.0 * $1.1 })
                }
            }
        }
        return out
    }

    /// Solves a × w = b (Gauss with pivoting); nil if a is singular.
    private static func solve(_ a: [[Double]], _ b: [Double]) -> [Double]? {
        let n = b.count
        var m = (0..<n).map { a[$0] + [b[$0]] }
        for col in 0..<n {
            let pivot = (col..<n).max { abs(m[$0][col]) < abs(m[$1][col]) }!
            if abs(m[pivot][col]) < 1e-9 { return nil }
            m.swapAt(col, pivot)
            for r in 0..<n where r != col {
                let factor = m[r][col] / m[col][col]
                for c in col...n { m[r][c] -= factor * m[col][c] }
            }
        }
        return (0..<n).map { m[$0][n] / m[$0][$0] }
    }

    /// A 3 × 3 average, so the light has no steps between cells.
    private static func smooth(_ cells: [Float], columns: Int, rows: Int) -> [Float] {
        var out = [Float](repeating: 0, count: cells.count)
        for row in 0..<rows {
            for column in 0..<columns {
                for k in 0..<3 {
                    var sum: Float = 0
                    var n: Float = 0
                    for r in max(0, row - 1)...min(rows - 1, row + 1) {
                        for c in max(0, column - 1)...min(columns - 1, column + 1) {
                            sum += cells[(r * columns + c) * 3 + k]
                            n += 1
                        }
                    }
                    out[(row * columns + column) * 3 + k] = sum / n
                }
            }
        }
        return out
    }
}
