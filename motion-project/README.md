# Kruz Motion Studio (Remotion + Three.js + After Effects)

This project contains both the **Remotion 3D Three.js + Flubber SVG Morph** source compositions and the **Adobe After Effects ExtendScript** generator for all 4 Kruz logo motion-graphic styles.

## 1. Remotion Studio (3D Three.js + SVG Morph)

```bash
cd motion-project
npm install
npm run studio
```

To render any style to MP4 (`H.264`, 60fps):

```bash
npm run render:1
npm run render:2
npm run render:3
npm run render:4
```

## 2. Adobe After Effects (`ae/KruzMotionStudio.jsx`)

1. Open **Adobe After Effects**.
2. Go to **File → Scripts → Run Script File...**
3. Select `motion-project/ae/KruzMotionStudio.jsx`.
4. All 4 compositions (`Kruz_Style1_BrandReel`, `Kruz_Style2_ElasticMorph`, `Kruz_Style3_BezierMacro`, `Kruz_Style4_MatchCut`) are generated automatically with native Bézier Shape Layers, `±23°` eye pills, Easy-Ease curves, and Motion Blur enabled.
