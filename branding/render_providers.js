// Renders official AI-provider logos (from the @lobehub/icons-static-svg package)
// into 160px-high PNGs shipped in res/drawable-nodpi/provider_<id>.png
const fs = require('fs');
const path = require('path');
const { Resvg } = require('@resvg/resvg-js');

const iconsDir = path.join(__dirname, 'node_modules', '@lobehub', 'icons-static-svg', 'icons');
const outDir = path.join(__dirname, '..', 'app', 'src', 'main', 'res', 'drawable-nodpi');
fs.mkdirSync(outDir, { recursive: true });

// provider id -> [svg basename, optional replacement for currentColor]
const map = {
  deepseek: ['deepseek-color'],
  openai: ['openai', '#111111'],
  anthropic: ['claude-color'],
  gemini: ['gemini-color'],
  xai: ['grok', '#111111'],
  moonshot: ['kimi-color'],
  qwen: ['qwen-color'],
  zhipu: ['zhipu-color'],
  minimax: ['minimax-color'],
  doubao: ['doubao-color'],
  baidu: ['baidu-color'],
  hunyuan: ['hunyuan-color'],
  spark: ['spark-color'],
  stepfun: ['stepfun-color'],
  yi: ['yi-color', '#111111'],
  siliconflow: ['siliconcloud-color'],
  openrouter: ['openrouter-color'],
  groq: ['groq', '#F55036'],
  mistral: ['mistral-color'],
  together: ['together-color'],
  fireworks: ['fireworks-color'],
  perplexity: ['perplexity-color'],
  nvidia: ['nvidia-color'],
  ollama: ['ollama', '#111111'],
  lmstudio: ['lmstudio', '#6C5CE7'],
};

let ok = 0;
for (const [id, [file, currentColor]] of Object.entries(map)) {
  const svgPath = path.join(iconsDir, file + '.svg');
  if (!fs.existsSync(svgPath)) { console.error('missing icon', id, file); continue; }
  let svg = fs.readFileSync(svgPath, 'utf8');
  if (currentColor) svg = svg.replace(/currentColor/g, currentColor);
  const resvg = new Resvg(svg, { fitTo: { mode: 'height', value: 160 }, background: 'rgba(0,0,0,0)' });
  const png = resvg.render().asPng();
  fs.writeFileSync(path.join(outDir, 'provider_' + id + '.png'), png);
  ok++;
  console.log('provider_' + id + '.png <- ' + file + '.svg (' + png.length + ' bytes)');
}
console.log('rendered', ok, 'provider logos');
