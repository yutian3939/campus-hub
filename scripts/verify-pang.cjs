// 用真实服务端验证签名与请求构造（与 Kotlin 实现同一套规则）。
// node scripts/verify-pang.cjs
const crypto = require('crypto');
const https = require('https');

const SECRET = 'nFU9pbG8YQoAe1kFh+E7eyrdlSLglwEJeA0wwHB1j5o=';
const VER = '1.151.1';
const TOKEN = process.env.PANG_TOKEN || '';
const SN = process.env.PANG_SN || '865403068317270';

function signFor(path, ts, tok) {
  let raw = 'appSecret=' + SECRET + '&channel=android_app&timestamp=' + ts;
  if (tok) raw += '&token=' + tok;
  raw += '&version=' + VER + '&' + path;
  return crypto.createHash('sha256').update(raw, 'utf8').digest('hex');
}

function call(path, body, tok) {
  return new Promise((resolve) => {
    const ts = String(Date.now());
    const sign = signFor(path, ts, tok);
    const data = Object.entries(body)
      .map(([k, v]) => k + '=' + encodeURIComponent(v))
      .join('&');
    const headers = {
      'Content-Type': 'application/x-www-form-urlencoded;charset=UTF-8',
      'Content-Length': Buffer.byteLength(data),
      sign,
      timestamp: ts,
      Version: VER,
      channel: 'android_app',
      phoneBrand: 'Android',
      'User-Agent':
        'QEUser/' + VER +
        ' (com.qiekj.user; build:402; Android 13; userChannel:android_app; version:' +
        VER + ') OkHttp/4.12.0',
    };
    if (tok) headers['Authorization'] = tok;
    const req = https.request(
      { host: 'userapi.qiekj.com', path, method: 'POST', headers, timeout: 15000 },
      (res) => {
        let d = '';
        res.on('data', (c) => (d += c));
        res.on('end', () => resolve(d));
      },
    );
    req.on('error', (e) => resolve('ERR ' + e.message));
    req.on('timeout', () => { resolve('TIMEOUT'); req.destroy(); });
    req.write(data);
    req.end();
  });
}

function pick(re, s) {
  const m = s.match(re);
  return m ? m[1] : null;
}

(async () => {
  console.log('========== 1. scan/v2（需要正确签名） ==========');
  const r1 = await call('/goods/scan/v2', { SN });
  console.log(r1.slice(0, 260));

  if (r1.includes('版本过低')) {
    console.log('❌ 签名不通过');
    process.exit(1);
  }
  const goodsId = pick(/"id":"(\d+)"/, r1);
  console.log('→ goodsId =', goodsId);
  if (!goodsId) { process.exit(1); }

  console.log('\n========== 2. goods/normal/details（无需 token） ==========');
  const r2 = await call('/goods/normal/details', { goodsId });
  const j = JSON.parse(r2).data;
  console.log('name         :', j.name);
  console.log('orgName      :', j.orgName);
  console.log('categoryCode :', j.categoryCode, j.categoryName);
  console.log('isBluetooth  :', j.isBluetooth, j.isBluetooth === 1 ? '(需 BLE 近场启动)' : '(可云端启动)');
  console.log('deviceCode   :', j.deviceErrorCode, '(null=空闲)');
  console.log('remainTime   :', j.remainTime);
  console.log('payTypes     :', j.payTypes);
  console.log('payment      :', j.payment);

  console.log('\n========== 3. 登录态接口 ==========');
  if (!TOKEN) {
    console.log('⏭  未设置 PANG_TOKEN，跳过');
  } else {
    const r3 = await call('/user/info', { token: TOKEN }, TOKEN);
    console.log('user/info  :', r3.slice(0, 200));
    const r4 = await call('/order/list', { page: 1, pageSize: 5, token: TOKEN }, TOKEN);
    console.log('order/list :', r4.slice(0, 300));
  }

  console.log('\n✅ 验证完成');
})();
