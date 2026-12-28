import SwiftUI

/// Monochrome wireframe logo combining Tux seated atop a macOS Finder-style drive icon.
struct Ext4SiliconLogoView: View {
    let color: Color

    var body: some View {
        Canvas { ctx, size in
            let side = min(size.width, size.height)
            let u = side / 48.0
            let ox = (size.width - side) / 2.0
            let oy = (size.height - side) / 2.0

            func pt(_ x: CGFloat, _ y: CGFloat) -> CGPoint {
                CGPoint(x: ox + x * u, y: oy + y * u)
            }

            let mainStyle = StrokeStyle(lineWidth: 2.1 * u, lineCap: .round, lineJoin: .round)
            let detailStyle = StrokeStyle(lineWidth: 1.55 * u, lineCap: .round, lineJoin: .round)

            // 1. Front rounded bezel
            let bezelRect = CGRect(x: ox + 6 * u, y: oy + 33.5 * u, width: 36 * u, height: 10 * u)
            ctx.stroke(Path(roundedRect: bezelRect, cornerRadius: 4.6 * u), with: .color(color), style: mainStyle)

            // Drive LED dot
            let ledCenter = pt(36.2, 38.5)
            let ledR = 1.55 * u
            ctx.fill(Path(ellipseIn: CGRect(x: ledCenter.x - ledR, y: ledCenter.y - ledR, width: ledR * 2, height: ledR * 2)), with: .color(color))

            // Left shell slope
            var leftShell = Path()
            leftShell.move(to: pt(6.7, 35.8))
            leftShell.addLine(to: pt(11.4, 26.8))
            leftShell.addQuadCurve(to: pt(14.3, 25.0), control: pt(12.3, 25.0))
            leftShell.addLine(to: pt(16.0, 25.0))
            ctx.stroke(leftShell, with: .color(color), style: mainStyle)

            // Right shell slope
            var rightShell = Path()
            rightShell.move(to: pt(41.3, 35.8))
            rightShell.addLine(to: pt(36.6, 26.8))
            rightShell.addQuadCurve(to: pt(33.7, 25.0), control: pt(35.7, 25.0))
            rightShell.addLine(to: pt(32.0, 25.0))
            ctx.stroke(rightShell, with: .color(color), style: mainStyle)

            // 2. Tux silhouette
            var tuxOutline = Path()
            tuxOutline.move(to: pt(15.8, 25.2))
            tuxOutline.addCurve(to: pt(16.6, 14.4), control1: pt(12.2, 22.8), control2: pt(13.0, 17.5))
            tuxOutline.addCurve(to: pt(24.0, 4.2), control1: pt(16.1, 7.8), control2: pt(19.3, 4.2))
            tuxOutline.addCurve(to: pt(31.4, 14.4), control1: pt(28.7, 4.2), control2: pt(31.9, 7.8))
            tuxOutline.addCurve(to: pt(32.2, 25.2), control1: pt(35.0, 17.5), control2: pt(35.8, 22.8))
            ctx.stroke(tuxOutline, with: .color(color), style: mainStyle)

            // Belly arch
            var tuxBelly = Path()
            tuxBelly.move(to: pt(18.6, 25.6))
            tuxBelly.addCurve(to: pt(24.0, 18.0), control1: pt(18.4, 20.0), control2: pt(20.8, 18.0))
            tuxBelly.addCurve(to: pt(29.4, 25.6), control1: pt(27.2, 18.0), control2: pt(29.6, 20.0))
            ctx.stroke(tuxBelly, with: .color(color), style: detailStyle)

            // Eyes
            let eyeR = 1.35 * u
            let lEye = pt(21.1, 10.7)
            let rEye = pt(26.9, 10.7)
            ctx.fill(Path(ellipseIn: CGRect(x: lEye.x - eyeR, y: lEye.y - eyeR, width: eyeR * 2, height: eyeR * 2)), with: .color(color))
            ctx.fill(Path(ellipseIn: CGRect(x: rEye.x - eyeR, y: rEye.y - eyeR, width: eyeR * 2, height: eyeR * 2)), with: .color(color))

            // Beak
            var beak = Path()
            beak.move(to: pt(21.0, 13.8))
            beak.addQuadCurve(to: pt(27.0, 13.8), control: pt(24.0, 12.1))
            beak.addQuadCurve(to: pt(21.0, 13.8), control: pt(24.0, 16.6))
            beak.closeSubpath()
            ctx.stroke(beak, with: .color(color), style: detailStyle)

            // Feet
            ctx.stroke(Path(roundedRect: CGRect(x: ox + 15.6 * u, y: oy + 25.4 * u, width: 6.2 * u, height: 3.2 * u), cornerRadius: 1.6 * u), with: .color(color), style: detailStyle)
            ctx.stroke(Path(roundedRect: CGRect(x: ox + 26.2 * u, y: oy + 25.4 * u, width: 6.2 * u, height: 3.2 * u), cornerRadius: 1.6 * u), with: .color(color), style: detailStyle)

            // Rim between feet
            var rim = Path()
            rim.move(to: pt(22.0, 26.8))
            rim.addLine(to: pt(26.0, 26.8))
            ctx.stroke(rim, with: .color(color), style: StrokeStyle(lineWidth: 1.6 * u, lineCap: .round))
        }
    }
}
