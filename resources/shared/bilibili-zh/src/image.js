// Keiyoushi ImageCipher.kt (Apache-2.0), revision recorded in NOTICE.
export function decryptImage(bytes, url, privateKey) {
  const cpxText = /[?&]cpx=([^&]+)/.exec(url)?.[1];
  if (!cpxText) return bytes;
  const cpx = base64.decodeBytes(decodeURIComponent(cpxText));
  const ts = parseInt(/[?&]ts=([^&]+)/.exec(url)?.[1],16);
  const length = bytes.length-70;
  if (length <= 69 || !Number.isSafeInteger(ts)) throw new Error('哔哩漫画图片数据不完整');
  const modes = {3:['ctr',25,25600],6:['cbc',33,21520],7:['ctr',25,25600],8:['ctr',31,25600]};
  const mode = modes[bytes[0]];
  if (!mode) throw new Error('哔哩漫画图片编码已变化');
  const positions = new Set();
  let state = (ts-length-69)>>>0;
  while(positions.size<69){state=(Math.imul(state,1664525)+1013904223)>>>0;positions.add(Math.floor(state/4294967296*length));}
  const markers=[...positions].sort((a,b)=>a-b);
  const serverKey=Uint8Array.from(markers.slice(4,69), p=>bytes[1+p]);
  const shared=base64.decodeBytes(crypto.p256SharedSecret(privateKey,base64.encodeBytes(serverKey)));
  const image=new Uint8Array(length);
  let start=0, offset=0;
  for(const position of markers){image.set(bytes.subarray(1+start,1+position),offset);offset+=position-start;start=position+1;}
  image.set(bytes.subarray(1+start),offset);
  const headSize=Math.min(mode[2],length);
  const head=crypto.aesDecrypt(image.subarray(0,headSize),shared,{mode:mode[0],iv:cpx.subarray(mode[1],mode[1]+16)});
  const result=new Uint8Array(head.length+length-headSize);result.set(head);result.set(image.subarray(headSize),head.length);
  return result;
}
