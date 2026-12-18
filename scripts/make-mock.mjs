// 本地测试用：生成 mock.html，在普通浏览器里模拟安卓 App 的原生插件（不会提交到仓库）
import { readFileSync, writeFileSync } from 'node:fs';
const mock = `<script>
window.__calls = [];
window.Capacitor = {
  isNativePlatform: () => true, getPlatform: () => 'android',
  addListener: (p, e, cb) => { (window.__ls = window.__ls || {})[p + '.' + e] = cb; return { remove(){} } },
  nativePromise: (p, m, o) => {
    const k = p + '.' + m; __calls.push([k, JSON.parse(JSON.stringify(o || {}))]);
    if (k === 'SpeechRecognition.start') return new Promise((res, rej) => { window.__sr = { res, rej } });
    if (k === 'LocalNotifications.requestPermissions') window.__notif = 'granted';
    const R = { 'App.getInfo': { version: '1.0.0', build: '1' }, 'SpeechRecognition.available': { available: window.__srAvail ?? true },
      'SpeechRecognition.checkPermissions': { speechRecognition: 'granted' },
      'LocalNotifications.getPending': { notifications: [] }, 'LocalNotifications.checkPermissions': { display: window.__notif || 'prompt' },
      'LocalNotifications.requestPermissions': { display: 'granted' }, 'LocalNotifications.checkExactNotificationSetting': { exact_alarm: 'denied' },
      'Filesystem.writeFile': { uri: 'file:///cache/x.json' } };
    return Promise.resolve(R[k] || {});
  }
};
</script>`;
writeFileSync('mock.html', readFileSync('index.html', 'utf8').replace('<head>', '<head>' + mock));
console.log('mock.html ready');
