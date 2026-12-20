const fs = require('fs');
const path = require('path');
const { Resvg } = require('@resvg/resvg-js');

const srcDir = path.join(__dirname, 'flags_extracted', 'country-flags-main', 'flags_svg');
const outDir = path.join(__dirname, '..', 'app', 'src', 'main', 'res', 'drawable-nodpi');
fs.mkdirSync(outDir, { recursive: true });
let count = 0;
let bytes = 0;
for (const file of fs.readdirSync(srcDir)) {
  if (!file.endsWith('.svg')) continue;
  const code = file.slice(0, -4).toLowerCase();
  if (!/^[a-z]{2}$/.test(code)) continue;
  const svg = fs.readFileSync(path.join(srcDir, file));
  try {
    const resvg = new Resvg(svg, {
      fitTo: { mode: 'height', value: 160 },
      background: 'rgba(0,0,0,0)',
    });
    const png = resvg.render().asPng();
    fs.writeFileSync(path.join(outDir, `flag_${code}.png`), png);
    count++;
    bytes += png.length;
  } catch (e) {
    console.error('failed', code, e.message);
  }
}
console.log('rendered', count, 'flags,', (bytes / 1024).toFixed(1), 'KB');
