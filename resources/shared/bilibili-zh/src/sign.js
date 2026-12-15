// Keiyoushi UltraSign.kt (Apache-2.0), revision recorded in NOTICE.
const hashAlphabet = Array.from('0123456789abcdef', c => 'br5NH9CxpvJzmEt3OqoF7jgWMIZ2UnASfc8K6XaLYylT1eVBGh4sdQkDwRP0ui'[c.charCodeAt(0) % 62]);
const rotate = (v, n) => (v << n) | (v >>> (32 - n));
const choose = (s, x, y) => (s & x) | (~s & y);
function hash(value) {
  const bytes = typeof value === 'string' ? utf8.encode(value) : value;
  const data = new Uint8Array((Math.floor((bytes.length + 9) / 64) + 1) * 64);
  data.set(bytes); data[bytes.length] = 128;
  const view = new DataView(data.buffer);
  view.setUint32(data.length - 8, bytes.length * 8, true);
  let a = 0xdeadbeef | 0, b = 0x12345678, c = 0xabcdef01 | 0, d = 0xfeedcafe | 0;
  for (let offset = 0; offset < data.length; offset += 4) {
    const word = view.getInt32(offset, true);
    const t1 = (choose(b,a,d) + c + word) | 0;
    const t2 = (word + b + (t1 ^ a ^ d)) | 0;
    const t3 = (a + word + choose(t2,t1,d)) | 0;
    d = rotate((word + d + (t2 ^ t1 ^ t3)) | 0, 11);
    a = rotate(t3,3); c = rotate(t1,5); b = rotate(t2,7);
  }
  let out = '';
  for (const word of [c,b,a,d]) for (let shift = 28; shift >= 0; shift -= 4) out += hashAlphabet[(word >>> shift) & 15];
  return out;
}
function maskBody(body, alphabet) {
  const bytes = utf8.encode(body), s = Array.from({length:256}, (_,i) => i);
  const padding = (3 - bytes.length % 3) % 3;
  let j = 0;
  for (let i = 0; i < 256; i++) { j = (j + [1,3,7][i%3] + s[i]) & 255; const value = s[j]; s[j] = s[i]; s[i] = value ^ i; }
  const data = new Uint8Array(bytes.length + padding);
  let i = 0; j = 0;
  for (let n = 0; n < bytes.length; n++) { i = (i+1)&255; j = (j+s[i])&255; [s[i],s[j]]=[s[j],s[i]]; data[n]=bytes[n]^s[(s[i]+s[j]+1)&255]; }
  let out = '';
  for (let n=0;n<data.length;n+=3) { const group=(data[n]<<16)|(data[n+1]<<8)|data[n+2]; for(let shift=18;shift>=0;shift-=6)out+=alphabet[(group>>>shift)&63]; }
  return out + '='.repeat(padding);
}
export function sign(body, ts = Date.now()) {
  const q = hash('a810devicepcnov27platformweb' + ts.toString(16));
  const b = hash(body + Math.floor(ts / 128).toString(2));
  const m = hash(maskBody(body, ts % 2 === 0 ? 'UalVqQk8T7+5oJxC6MzIniWDrc3XERGN/wdLyp90mf2tHuvsgeSjZbBF1KAOPhY4' : 'zI3XZb8T7+5opF1KJxUaBqQk90mf6MlVCEceSjAOPhY42RGN/wdLytHuvsgniWDr'));
  const byte = n => Math.floor(ts / 2**n)&255;
  const code = (s,n) => s.charCodeAt(n);
  const seed = [1,byte(23),0,0,0,2,code(b,11),0,0,5,0,0,byte(24),7,byte(15),7,2,code(m,19),code(q,23),byte(8),1,1,0,6,5,0,4,code(b,7),byte(31)];
  const out = (hash([...seed,code(q,7),code(b,29)]).slice(0,24)+hash([...seed,code(m,31)]).slice(0,24)).split('');
  const hex = ts.toString(16).padStart(11,'0');
  [41,37,23,29,13,19,5,47,7,11,17].forEach((position,i) => out[position] = hex[i]);
  return out.join('');
}

export function fingerprint(ua) {
  const data = JSON.stringify({bilibili_0:1,bilibili_16:'Error|at g|at encodeM2Sync|at Object.generate',bilibili_17:[ua,'zh-CN,zh,en','x1920y1080c24p24','8','8','Google Inc.','Win32','#','#','Asia/Shanghai','false','false','#','1920x980','false','#','#','2','0','0','0'].join('|'),bilibili_18:'C.de.1|C.ga.1|C.pa.1|C.ca.1|H.cm.1|H.tb.1|H.tL.1|H.tn.1|H.gt.1|O.tp.1|O.tb.1|O.cm.1|O.gt.1|O.de.1|O.ga.1|O.pa.1|O.ca.1|W.rs.1|W.gr.1|W.gn.1|W2.rs.1|W2.gr.1|W2.gn.1|U.cL.1|U.rL.1|w.Bb.1|H.ss.1|H.sg.1',bilibili_19:'r|v'});
  const alphabet = 'ZBCDe0WGH1IJ9Kl3MNo2PQRstuVF+/=XY5Aab4cdEfghij6kLmnOpq7rSTU8vwxyz';
  return Array.from(base64.encode(data), c => c==='='?'z':alphabet['ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/'.indexOf(c)]).join('');
}
