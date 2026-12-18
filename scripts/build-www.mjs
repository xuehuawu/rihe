// 把网页版的文件复制到 www/，给安卓 App 打包用（网页版和 App 共用同一份 index.html）
import { cpSync, mkdirSync, rmSync } from 'node:fs';
const files = ['index.html', 'manifest.webmanifest', 'icon-192.png', 'icon-512.png', 'icon-maskable.png', 'apple-touch-icon.png'];
rmSync('www', { recursive: true, force: true });
mkdirSync('www');
for (const f of files) cpSync(f, `www/${f}`);
console.log(`www/ ready (${files.length} files)`);
