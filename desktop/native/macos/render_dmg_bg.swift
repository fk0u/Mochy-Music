// Renders an exact 660x420 pt Mochy Music branded macOS DMG installer background.
// - Exact 660x420 px (72 DPI) so macOS Finder maps 1:1 with zero cropping on every Mac.
// - Pure-dark Mochy outer frame (#08080B) with subtle dot grid, ambient glow, official MochyMark,
//   and Inter Bold wordmark.
// - High-contrast frosted silver-white center drop card so Finder's always-black DMG icon labels
//   ("Mochy Music.app" & "Applications") are 100% legible and the dark squircle app icon pops!

import Foundation
import AppKit
import CoreGraphics
import CoreText

let args = CommandLine.arguments
guard args.count >= 3 else {
    fputs("Usage: swift render_dmg_bg.swift <fonts_dir> <output_png>\n", stderr)
    exit(1)
}
let fontsDir = args[1]
let outPath = args[2]

for name in ["inter_regular.ttf", "inter_medium.ttf", "inter_semibold.ttf", "inter_bold.ttf"] {
    let url = URL(fileURLWithPath: "\(fontsDir)/\(name)") as CFURL
    CTFontManagerRegisterFontsForURL(url, .process, nil)
}

let width = 660
let height = 420
let w = CGFloat(width)
let h = CGFloat(height)

let cs = CGColorSpaceCreateDeviceRGB()
let ctx = CGContext(
    data: nil,
    width: width,
    height: height,
    bitsPerComponent: 8,
    bytesPerRow: 0,
    space: cs,
    bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
)!

ctx.setAllowsAntialiasing(true)
ctx.setShouldAntialias(true)
ctx.interpolationQuality = .high

// 1. Pure dark Mochy ground (#08080B)
ctx.setFillColor(CGColor(red: 0.031, green: 0.031, blue: 0.043, alpha: 1.0))
ctx.fill(CGRect(x: 0, y: 0, width: w, height: h))

// 2. Subtle ambient radial glows
func drawRadialGlow(center: CGPoint, radius: CGFloat, r: CGFloat, g: CGFloat, b: CGFloat, alpha: CGFloat) {
    let colors = [
        CGColor(red: r, green: g, blue: b, alpha: alpha),
        CGColor(red: r, green: g, blue: b, alpha: 0.0),
    ] as CFArray
    let grad = CGGradient(colorsSpace: cs, colors: colors, locations: [0.0, 1.0])!
    ctx.drawRadialGradient(grad, startCenter: center, startRadius: 0, endCenter: center, endRadius: radius, options: [])
}

drawRadialGlow(center: CGPoint(x: w * 0.25, y: h * 0.85), radius: w * 0.45, r: 0.62, g: 0.72, b: 0.96, alpha: 0.16)
drawRadialGlow(center: CGPoint(x: w * 0.78, y: h * 0.15), radius: w * 0.40, r: 0.50, g: 0.58, b: 0.82, alpha: 0.12)

// 3. Signature Mochy dot-grid background (TvKit.tvDots)
ctx.setFillColor(CGColor(red: 1, green: 1, blue: 1, alpha: 0.06))
let dotStep: CGFloat = 18
var dy: CGFloat = dotStep / 2
while dy < h {
    var dx: CGFloat = dotStep / 2
    while dx < w {
        ctx.fillEllipse(in: CGRect(x: dx - 0.9, y: dy - 0.9, width: 1.8, height: 1.8))
        dx += dotStep
    }
    dy += dotStep
}

// 4. High-contrast frosted silver-white center drop card (y: 86..306 in bottom-up coords -> top-down y: 114..334)
// Keeps Finder's always-black icon labels razor-sharp while making Mochy's dark squircle icon stand out!
let cardRect = CGRect(x: 52, y: 82, width: w - 104, height: 222)
let cardPath = CGPath(roundedRect: cardRect, cornerWidth: 24, cornerHeight: 24, transform: nil)
ctx.saveGState()
ctx.addPath(cardPath)
ctx.clip()
let cardGrad = CGGradient(
    colorsSpace: cs,
    colors: [
        CGColor(red: 0.94, green: 0.94, blue: 0.96, alpha: 0.97),
        CGColor(red: 0.85, green: 0.86, blue: 0.89, alpha: 0.96),
    ] as CFArray,
    locations: [0.0, 1.0]
)!
ctx.drawLinearGradient(cardGrad, start: CGPoint(x: cardRect.midX, y: cardRect.maxY), end: CGPoint(x: cardRect.midX, y: cardRect.minY), options: [])
ctx.restoreGState()

ctx.saveGState()
ctx.addPath(cardPath)
ctx.setStrokeColor(CGColor(red: 1, green: 1, blue: 1, alpha: 0.55))
ctx.setLineWidth(1.2)
ctx.strokePath()
ctx.restoreGState()

// 5. Sleek dark monochrome arrow pill centered between Mochy Music.app (x=185) and Applications (x=475)
let arrowCenterY: CGFloat = 202
let pillRect = CGRect(x: w / 2 - 30, y: arrowCenterY - 15, width: 60, height: 30)
let pillPath = CGPath(roundedRect: pillRect, cornerWidth: 15, cornerHeight: 15, transform: nil)
ctx.saveGState()
ctx.addPath(pillPath)
ctx.setFillColor(CGColor(red: 0.08, green: 0.08, blue: 0.10, alpha: 0.92))
ctx.fillPath()

ctx.setStrokeColor(CGColor(red: 1, green: 1, blue: 1, alpha: 0.95))
ctx.setLineWidth(2.6)
ctx.setLineCap(.round)
ctx.setLineJoin(.round)
ctx.move(to: CGPoint(x: w / 2 - 12, y: arrowCenterY))
ctx.addLine(to: CGPoint(x: w / 2 + 11, y: arrowCenterY))
ctx.move(to: CGPoint(x: w / 2 + 4, y: arrowCenterY + 7))
ctx.addLine(to: CGPoint(x: w / 2 + 11.5, y: arrowCenterY))
ctx.addLine(to: CGPoint(x: w / 2 + 4, y: arrowCenterY - 7))
ctx.strokePath()
ctx.restoreGState()

// 6. Top brand header: Official MochyMark + "mochy music" + "macOS" pill
ctx.saveGState()
let markSize: CGFloat = 34
let markX: CGFloat = w / 2 - 124
let markTopY: CGFloat = h - 42
ctx.translateBy(x: markX, y: markTopY)
ctx.scaleBy(x: markSize / 128.0, y: -markSize / 139.0)
ctx.translateBy(x: -58, y: -48)

let tri = CGMutablePath()
tri.move(to: CGPoint(x: 163.5, y: 96.3493))
tri.addCurve(to: CGPoint(x: 163.5, y: 139.651), control1: CGPoint(x: 180.167, y: 105.972), control2: CGPoint(x: 180.167, y: 130.028))
tri.addLine(to: CGPoint(x: 108, y: 171.694))
tri.addCurve(to: CGPoint(x: 70.5, y: 150.043), control1: CGPoint(x: 91.3333, y: 181.316), control2: CGPoint(x: 70.5, y: 169.288))
tri.addLine(to: CGPoint(x: 70.5, y: 85.9569))
tri.addCurve(to: CGPoint(x: 108, y: 64.3063), control1: CGPoint(x: 70.5, y: 66.7119), control2: CGPoint(x: 91.3333, y: 54.6838))
tri.closeSubpath()
ctx.addPath(tri)
ctx.setStrokeColor(CGColor(red: 1, green: 1, blue: 1, alpha: 1))
ctx.setLineWidth(19)
ctx.setLineJoin(.round)
ctx.strokePath()

let eye = CGMutablePath()
eye.move(to: CGPoint(x: 97, y: 112))
eye.addLine(to: CGPoint(x: 108.5, y: 98))
eye.addLine(to: CGPoint(x: 120, y: 112))
ctx.addPath(eye)
ctx.setLineWidth(11)
ctx.setLineCap(.round)
ctx.setLineJoin(.round)
ctx.strokePath()

let smile = CGMutablePath()
smile.move(to: CGPoint(x: 110.325, y: 125))
smile.addCurve(to: CGPoint(x: 142.944, y: 149.92), control1: CGPoint(x: 111.871, y: 133.439), control2: CGPoint(x: 121.868, y: 148.704))
ctx.addPath(smile)
ctx.strokePath()
ctx.restoreGState()

// Text drawing
let nsCtx = NSGraphicsContext(cgContext: ctx, flipped: false)
NSGraphicsContext.saveGraphicsState()
NSGraphicsContext.current = nsCtx

func drawText(_ text: String, x: CGFloat, y: CGFloat, size: CGFloat, weight: NSFont.Weight, color: NSColor, kern: CGFloat = 0, centered: Bool = false) {
    let font = NSFont(name: weight == .bold ? "Inter-Bold" : (weight == .semibold ? "Inter-SemiBold" : "Inter-Medium"), size: size)
        ?? NSFont.systemFont(ofSize: size, weight: weight)
    let attrs: [NSAttributedString.Key: Any] = [
        .font: font,
        .foregroundColor: color,
        .kern: kern,
    ]
    let str = NSAttributedString(string: text, attributes: attrs)
    let sz = str.size()
    let drawX = centered ? (x - sz.width / 2) : x
    str.draw(at: CGPoint(x: drawX, y: y))
}

drawText("mochy music", x: w / 2 - 78, y: h - 72, size: 24, weight: .bold, color: .white, kern: -0.9)

// "macOS" pill badge
let badgeRect = CGRect(x: w / 2 + 80, y: h - 67, width: 52, height: 20)
let badgePath = CGPath(roundedRect: badgeRect, cornerWidth: 10, cornerHeight: 10, transform: nil)
ctx.addPath(badgePath)
ctx.setFillColor(CGColor(red: 1, green: 1, blue: 1, alpha: 0.14))
ctx.fillPath()
drawText("macOS", x: badgeRect.midX, y: badgeRect.minY + 4, size: 10, weight: .semibold, color: NSColor(white: 0.94, alpha: 1), centered: true)

// Bottom instructions & GPL-3.0 credit
drawText("Drag Mochy Music to Applications to install", x: w / 2, y: 44, size: 13, weight: .semibold, color: NSColor(white: 0.92, alpha: 1), kern: -0.2, centered: true)
drawText("Intel · AMD · Apple Silicon  •  Open Source (GPL-3.0)", x: w / 2, y: 22, size: 10, weight: .medium, color: NSColor(white: 0.56, alpha: 1), centered: true)

NSGraphicsContext.restoreGraphicsState()

let outImg = ctx.makeImage()!
let rep = NSBitmapImageRep(cgImage: outImg)
let pngData = rep.representation(using: .png, properties: [:])!
try pngData.write(to: URL(fileURLWithPath: outPath))
print("Rendered 1:1 Mochy DMG background (\(width)x\(height)) to \(outPath)")
