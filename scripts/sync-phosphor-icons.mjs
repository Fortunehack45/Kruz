import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
const ROOT = path.resolve(__dirname, '..');
const DEFS_DIR = path.join(ROOT, 'web', 'node_modules', '@phosphor-icons', 'react', 'dist', 'defs');
const OUT_FILE = path.join(
  ROOT,
  'android',
  'app',
  'src',
  'main',
  'java',
  'com',
  'kruz',
  'app',
  'ui',
  'components',
  'KruzIcons.kt',
);

const ICON_SPECS = [
  // Bottom bar
  ['House', ['regular', 'fill']],
  ['UsersThree', ['regular', 'fill']],
  ['VideoCamera', ['regular', 'fill']],
  ['PlayCircle', ['regular', 'fill']],
  ['ChatCircle', ['regular', 'fill']],
  // Header & nav
  ['Plus', ['bold']],
  ['Bell', ['regular']],
  ['MagnifyingGlass', ['bold']],
  ['ArrowLeft', ['regular', 'bold']],
  ['DotsThree', ['bold']],
  ['X', ['bold']],
  ['CaretDown', ['bold']],
  ['CaretRight', ['bold']],
  ['ArrowUp', ['bold']],
  ['ArrowRight', ['bold']],
  // Feed / Thread / Reels actions
  ['Heart', ['regular', 'fill']],
  ['ChatCircleDots', ['fill']],
  ['Repeat', ['regular', 'bold']],
  ['BookmarkSimple', ['regular', 'fill']],
  ['Export', ['regular']],
  ['ShareFat', ['regular', 'fill']],
  ['ChartBar', ['regular']],
  ['Check', ['bold']],
  ['CheckCircle', ['fill']],
  ['MusicNotes', ['fill']],
  ['Play', ['fill']],
  ['Pause', ['fill']],
  // Sidebar / Profile / Edit / Compose / Chat / Vibe / Settings
  ['User', ['regular']],
  ['Broadcast', ['regular']],
  ['MapPin', ['regular']],
  ['GraduationCap', ['regular']],
  ['CalendarBlank', ['regular']],
  ['LinkSimple', ['regular']],
  ['GearSix', ['regular']],
  ['Moon', ['regular']],
  ['Sun', ['regular']],
  ['Camera', ['bold']],
  ['EyeSlash', ['regular', 'fill']],
  ['LockSimple', ['fill']],
  ['Globe', ['regular']],
  ['Phone', ['regular']],
  ['PhoneDisconnect', ['fill']],
  ['PaperPlaneRight', ['fill']],
  ['Image', ['regular', 'fill']],
  ['Hash', ['regular']],
  ['CameraRotate', ['fill']],
  ['Microphone', ['fill']],
  ['MicrophoneSlash', ['fill']],
  ['Flag', ['fill']],
  ['ShieldCheck', ['fill']],
  ['SpeakerHigh', ['fill']],
  ['SlidersHorizontal', ['regular']],
  ['PencilSimpleLine', ['regular']],
  ['Minus', ['bold']],
  ['WifiHigh', ['regular']],
  ['Warning', ['fill']],
  ['At', ['regular']],
  ['Checks', ['bold']],
  ['HandPalm', ['regular', 'fill']],
  ['Waveform', ['bold']],
  ['Smiley', ['regular']],
  ['Info', ['regular']],
  ['PaintBrush', ['regular']],
  // v11: Premium, Verified Orgs, Creator Studio, Post Market, Wallet & Discord Chat
  ['Crown', ['regular', 'fill']],
  ['Buildings', ['regular', 'fill']],
  ['Sparkle', ['regular', 'fill']],
  ['TrendUp', ['regular', 'bold']],
  ['TrendDown', ['bold']],
  ['ChartLineUp', ['regular', 'bold']],
  ['Lightbulb', ['regular', 'fill']],
  ['Wallet', ['regular', 'fill']],
  ['ArrowDownLeft', ['bold']],
  ['ArrowUpRight', ['bold']],
  ['Coins', ['regular', 'fill']],
  ['Lightning', ['regular', 'fill']],
  ['SpeakerSimpleHigh', ['regular']],
  ['Users', ['regular']],
  ['Bank', ['regular']],
  ['CurrencyNgn', ['bold']],
  ['ShieldStar', ['fill']],
  ['SealCheck', ['fill']],
  ['ArrowsLeftRight', ['bold']],
  ['Clock', ['regular']],
  ['ArrowBendUpLeft', ['bold']],
  ['PlusCircle', ['regular']],
  // v12: Non-cash KZ Wallet, X Creator Studio & Academy
  ['Gift', ['regular', 'fill']],
  ['BookOpen', ['regular']],
  ['Question', ['regular']],
  ['Flame', ['fill']],
  ['Headset', ['regular']],
];

function extractWeightPaths(fileContent, iconName, weight) {
  const marker = `"${weight}"`;
  const startIdx = fileContent.indexOf(marker);
  if (startIdx === -1) {
    throw new Error(`Weight "${weight}" not found in ${iconName}.es.js`);
  }
  const nextArrIdx = fileContent.indexOf('\n  ],', startIdx);
  const blockEnd = nextArrIdx === -1 ? fileContent.length : nextArrIdx;
  const block = fileContent.slice(startIdx, blockEnd);

  const paths = [];
  const pathRegex = /createElement\("path",\s*\{([^}]+)\}\)/g;
  let m;
  while ((m = pathRegex.exec(block)) !== null) {
    const attrs = m[1];
    const dMatch = attrs.match(/d:\s*"([^"]+)"/);
    if (dMatch) paths.push(dMatch[1]);
  }
  if (paths.length === 0) {
    throw new Error(`No <path d="..."> found for ${iconName} (${weight})`);
  }
  return paths;
}

function propName(iconName, weight) {
  if (weight === 'regular') return iconName;
  const cap = weight[0].toUpperCase() + weight.slice(1);
  return `${iconName}${cap}`;
}

const entries = [];
const missing = [];

for (const [iconName, weights] of ICON_SPECS) {
  const filePath = path.join(DEFS_DIR, `${iconName}.es.js`);
  if (!fs.existsSync(filePath)) {
    missing.push(iconName);
    continue;
  }
  const content = fs.readFileSync(filePath, 'utf8');
  for (const w of weights) {
    const ds = extractWeightPaths(content, iconName, w);
    entries.push({ name: propName(iconName, w), iconName, weight: w, ds });
  }
}

if (missing.length > 0) {
  console.error('Missing Phosphor icon defs:', missing.join(', '));
  process.exit(1);
}

const lines = [];
lines.push('package com.kruz.app.ui.components');
lines.push('');
lines.push('import androidx.compose.foundation.Canvas');
lines.push('import androidx.compose.foundation.layout.size');
lines.push('import androidx.compose.runtime.Composable');
lines.push('import androidx.compose.ui.Modifier');
lines.push('import androidx.compose.ui.graphics.Color');
lines.push('import androidx.compose.ui.graphics.Path');
lines.push('import androidx.compose.ui.graphics.SolidColor');
lines.push('import androidx.compose.ui.graphics.StrokeCap');
lines.push('import androidx.compose.ui.graphics.StrokeJoin');
lines.push('import androidx.compose.ui.graphics.drawscope.Fill');
lines.push('import androidx.compose.ui.graphics.drawscope.Stroke');
lines.push('import androidx.compose.ui.graphics.vector.ImageVector');
lines.push('import androidx.compose.ui.graphics.vector.PathParser');
lines.push('import androidx.compose.ui.unit.Dp');
lines.push('import androidx.compose.ui.unit.dp');
lines.push('import com.kruz.app.ui.theme.LocalKruzPalette');
lines.push('');
lines.push('/**');
lines.push(' * Auto-generated by scripts/sync-phosphor-icons.mjs from');
lines.push(' * web/node_modules/@phosphor-icons/react/dist/defs ES modules.');
lines.push(' * Exact 1:1 icon geometry with the Kruz web app (256x256 viewport).');
lines.push(' */');
lines.push('object KruzIcons {');
lines.push('    private fun buildPhosphorIcon(name: String, vararg pathData: String): ImageVector {');
lines.push('        val builder = ImageVector.Builder(');
lines.push('            name = name,');
lines.push('            defaultWidth = 24.dp,');
lines.push('            defaultHeight = 24.dp,');
lines.push('            viewportWidth = 256f,');
lines.push('            viewportHeight = 256f,');
lines.push('        )');
lines.push('        pathData.forEach { d ->');
lines.push('            builder.addPath(');
lines.push('                pathData = PathParser().parsePathString(d).toNodes(),');
lines.push('                fill = SolidColor(Color.White),');
lines.push('            )');
lines.push('        }');
lines.push('        return builder.build()');
lines.push('    }');
lines.push('');

for (const e of entries) {
  const args = e.ds.map((d) => `"${d}"`).join(',\n        ');
  lines.push(`    val ${e.name}: ImageVector by lazy {`);
  lines.push(`        buildPhosphorIcon(\n            "${e.name}",\n            ${args},\n        )`);
  lines.push('    }');
}

lines.push('}');
lines.push('');
lines.push('/** Exact 1:1 copy of web VerifiedSeal (12-point scalloped badge: coral for Premium/Pro, gold for Verified Orgs). */');
lines.push('@Composable');
lines.push('fun KruzVerifiedSeal(size: Dp = 14.dp, isOrg: Boolean = false, modifier: Modifier = Modifier) {');
lines.push('    val p = LocalKruzPalette.current');
lines.push('    val fillColor = if (isOrg) Color(0xFFF5B82E) else p.brand');
lines.push('    val checkColor = if (isOrg) Color(0xFF0C0C0E) else Color.White');
lines.push('    val badgePath = PathParser().parsePathString(');
lines.push('        "M10 1.4 12.3 3l2.8-.2 1.1 2.6 2.4 1.4-.5 2.7 1.3 2.5-1.9 2-.3 2.8-2.8.5-1.9 2-2.5-1.2-2.5 1.2-1.9-2-2.8-.5-.3-2.8-1.9-2 1.3-2.5-.5-2.7 2.4-1.4 1.1-2.6 2.8.2L10 1.4Z",');
lines.push('    ).toPath()');
lines.push('    Canvas(modifier = modifier.size(size)) {');
lines.push('        val sx = this.size.width / 20f');
lines.push('        val sy = this.size.height / 20f');
lines.push('        val scaled = Path().apply {');
lines.push('            addPath(badgePath)');
lines.push('            transform(androidx.compose.ui.graphics.Matrix().apply { scale(sx, sy) })');
lines.push('        }');
lines.push('        drawPath(scaled, color = fillColor, style = Fill)');
lines.push('        val check = Path().apply {');
lines.push('            moveTo(6.7f * sx, 10.1f * sy)');
lines.push('            lineTo(8.8f * sx, 12.3f * sy)');
lines.push('            lineTo(13.3f * sx, 7.7f * sy)');
lines.push('        }');
lines.push('        drawPath(');
lines.push('            check,');
lines.push('            color = checkColor,');
lines.push('            style = Stroke(width = 1.95f * sx, cap = StrokeCap.Round, join = StrokeJoin.Round),');
lines.push('        )');
lines.push('    }');
lines.push('}');
lines.push('');
lines.push('/**');
lines.push(' * Curved-tip rounded fat upvote / downvote arrow — exact 1:1 geometry with');
lines.push(' * web/src/components/Icons.tsx VoteUpGlyph & VoteDownGlyph (24x24 viewBox).');
lines.push(' */');
lines.push('@Composable');
lines.push('fun KruzVoteArrow(');
lines.push('    up: Boolean,');
lines.push('    filled: Boolean,');
lines.push('    tint: Color,');
lines.push('    size: Dp = 18.dp,');
lines.push('    modifier: Modifier = Modifier,');
lines.push(') {');
lines.push('    Canvas(modifier = modifier.size(size)) {');
lines.push('        val s = this.size.minDimension / 24f');
lines.push('        fun py(y: Float) = (if (up) y else (24f - y)) * s');
lines.push('        fun px(x: Float) = x * s');
lines.push('');
lines.push('        val arrow = Path().apply {');
lines.push('            // Smooth curved apex tip + rounded outer wings + curved shoulders + rounded stem base');
lines.push('            moveTo(px(10.6f), py(4.2f))');
lines.push('            quadraticTo(px(12f), py(2.5f), px(13.4f), py(4.2f))');
lines.push('            lineTo(px(19.6f), py(11.3f))');
lines.push('            quadraticTo(px(20.6f), py(12.5f), px(19.0f), py(12.5f))');
lines.push('            lineTo(px(16.1f), py(12.5f))');
lines.push('            quadraticTo(px(15.2f), py(12.5f), px(15.2f), py(13.4f))');
lines.push('            lineTo(px(15.2f), py(18.6f))');
lines.push('            quadraticTo(px(15.2f), py(20.5f), px(13.3f), py(20.5f))');
lines.push('            lineTo(px(10.7f), py(20.5f))');
lines.push('            quadraticTo(px(8.8f), py(20.5f), px(8.8f), py(18.6f))');
lines.push('            lineTo(px(8.8f), py(13.4f))');
lines.push('            quadraticTo(px(8.8f), py(12.5f), px(7.9f), py(12.5f))');
lines.push('            lineTo(px(5.0f), py(12.5f))');
lines.push('            quadraticTo(px(3.4f), py(12.5f), px(4.4f), py(11.3f))');
lines.push('            close()');
lines.push('        }');
lines.push('');
lines.push('        if (filled) {');
lines.push('            drawPath(arrow, color = tint, style = Fill)');
lines.push('        }');
lines.push('        drawPath(');
lines.push('            arrow,');
lines.push('            color = tint,');
lines.push('            style = Stroke(');
lines.push('                width = 1.9f * s,');
lines.push('                cap = StrokeCap.Round,');
lines.push('                join = StrokeJoin.Round,');
lines.push('            ),');
lines.push('        )');
lines.push('    }');
lines.push('}');
lines.push('');
lines.push('/** Kruz Points (KZ) non-cash coin medallion — exact 1:1 copy of web KzCoinMark (24x24). */');
lines.push('@Composable');
lines.push('fun KzCoinMark(size: Dp = 18.dp, modifier: Modifier = Modifier) {');
lines.push('    Canvas(modifier = modifier.size(size)) {');
lines.push('        val s = this.size.minDimension / 24f');
lines.push('        val center = androidx.compose.ui.geometry.Offset(12f * s, 12f * s)');
lines.push('        drawCircle(color = Color(0xFF18181D), radius = 10.25f * s, center = center)');
lines.push('        drawCircle(color = Color(0x38FFFFFF), radius = 10.25f * s, center = center, style = Stroke(width = 1.5f * s))');
lines.push('        val kPath = Path().apply {');
lines.push('            moveTo(8.7f * s, 7.2f * s)');
lines.push('            lineTo(8.7f * s, 16.8f * s)');
lines.push('            moveTo(8.9f * s, 12.1f * s)');
lines.push('            lineTo(14.1f * s, 7.3f * s)');
lines.push('            moveTo(11.1f * s, 10.2f * s)');
lines.push('            lineTo(14.9f * s, 16.8f * s)');
lines.push('        }');
lines.push('        drawPath(kPath, color = Color.White, style = Stroke(width = 2f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))');
lines.push('        drawCircle(color = Color(0xFFFF5A36), radius = 1.7f * s, center = androidx.compose.ui.geometry.Offset(16.9f * s, 7.6f * s))');
lines.push('    }');
lines.push('}');
lines.push('');
lines.push('');

fs.mkdirSync(path.dirname(OUT_FILE), { recursive: true });
fs.writeFileSync(OUT_FILE, lines.join('\n'), 'utf8');
console.log(`Generated ${OUT_FILE} with ${entries.length} exact Phosphor icons.`);
