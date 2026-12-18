// 本地测试用：生成 mock.html，在普通浏览器里模拟安卓 App 的原生插件（不会提交到仓库）
// 控制台里可以：__sr.res({text}) / __sr.rej({code, message}) 结束识别；__emit('RiheSpeech.partial', {text}) 发事件
import { readFileSync, writeFileSync } from 'node:fs';
const mock = `<script>
window.__calls = []; window.__ls = {};
try { window.__info = JSON.parse(sessionStorage.__mockinfo || 'null') || undefined } catch (e) {}
window.__emit = (k, d) => (__ls[k] || []).forEach(cb => cb(d));
window.Capacitor = {
  isNativePlatform: () => true, getPlatform: () => 'android',
  addListener: (p, e, cb) => { const k = p + '.' + e; (__ls[k] = __ls[k] || []).push(cb); return { remove(){ __ls[k] = __ls[k].filter(x => x !== cb) } } },
  nativePromise: (p, m, o) => {
    const k = p + '.' + m; __calls.push([k, JSON.parse(JSON.stringify(o || {}))]);
    if (k === 'RiheSpeech.start') return new Promise((res, rej) => { window.__sr = { res, rej } });
    if (k === 'RiheSpeech.popup') return new Promise((res, rej) => { window.__pp = { res, rej } });
    if (k === 'LocalNotifications.requestPermissions') window.__notif = 'granted';
    if (window.__fail && window.__fail[k]) return Promise.reject(window.__fail[k]);
    const R = { 'App.getInfo': { version: '1.0.0', build: '1' },
      'RiheSpeech.info': Object.assign({ available: true, panel: 'com.huawei.vassistant', services: ['com.huawei.vassistant/.Svc'], defaultService: 'com.huawei.vassistant/.Svc', mic: 'granted', sdk: 35, device: 'HUAWEI Test' }, window.__info || {}),
      'RiheSpeech.checkMic': { mic: 'granted' }, 'RiheSpeech.requestMic': { mic: 'granted' },
      'LocalNotifications.getPending': { notifications: [] }, 'LocalNotifications.checkPermissions': { display: window.__notif || 'prompt' },
      'LocalNotifications.requestPermissions': { display: 'granted' }, 'LocalNotifications.checkExactNotificationSetting': { exact_alarm: 'denied' },
      'Filesystem.writeFile': { uri: 'file:///cache/x.json' } };
    return Promise.resolve(R[k] || {});
  }
};
</script>`;
writeFileSync('mock.html', readFileSync('index.html', 'utf8').replace('<head>', '<head>' + mock));
console.log('mock.html ready');
