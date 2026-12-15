/** Parse string/number/array literals and their concatenation; no identifiers, calls or evaluation. */
export function readJsData(input, prefixOnly = false, variables = Object.create(null)) {
  let index=0;
  const skip=()=>{while(/\s/.test(input[index]||'')&&index<input.length)index++;};
  function value(){skip();const token=input[index];
    if(token==='"'||token==="'"){
      index++;let result='';
      while(index<input.length){let character=input[index++];if(character===token)return result;if(character!=='\\'){result+=character;continue;}character=input[index++];
        const escape={n:'\n',r:'\r',t:'\t',b:'\b',f:'\f',v:'\v','0':'\0'};
        if(character==='x'||character==='u'){const size=character==='x'?2:4;const digits=input.slice(index,index+size);if(!new RegExp('^[0-9a-fA-F]{'+size+'}$').test(digits))throw new Error('无效的字符串转义');result+=String.fromCharCode(parseInt(digits,16));index+=size;}
        else if(character==='\n'){}else if(character==='\r'){if(input[index]==='\n')index++;}else result+=escape[character]??character;
      }
      throw new Error('字符串未结束');
    }
    if(token==='['){index++;const array=[];skip();while(input[index]!==']'){if(array.length>=10000)throw new Error('数据数组过大');array.push(expression());skip();if(input[index]===','){index++;skip();}else if(input[index]!==']')throw new Error('数组数据格式不正确');}index++;return array;}
    if(token==='('){index++;const result=expression();skip();if(input[index++]!==')')throw new Error('数据括号未结束');return result;}
    const number=/^-?\d+(?:\.\d+)?/.exec(input.slice(index));if(number){index+=number[0].length;return Number(number[0]);}
    const identifier=/^[A-Za-z_$][\w$]*/.exec(input.slice(index));if(identifier&&Object.prototype.hasOwnProperty.call(variables,identifier[0])){index+=identifier[0].length;return variables[identifier[0]];}
    throw new Error('仅允许字符串、数字和数组数据');
  }
  function expression(){let result=value();skip();while(input[index]==='+'){index++;const right=value();if(Array.isArray(result)||Array.isArray(right))throw new Error('不支持数组运算');result=typeof result==='string'||typeof right==='string'?String(result)+String(right):result+right;skip();}return result;}
  const result=expression();skip();if(prefixOnly)return{value:result,length:index};if(index!==input.length)throw new Error('数据包含不受支持的表达式');return result;
}

/** Decode the data arguments of the standard Packer format, ignoring its function body entirely. */
export function unpackData(input) {
  let script=input.trim();
  for(let depth=0;depth<5&&/eval\s*\(\s*function\s*\(p\s*,a\s*,c\s*,k/.test(script);depth++){
    const candidates=[...script.matchAll(/}\s*\(\s*(?=["'])/g)];
    const opening=candidates.at(-1);if(!opening)throw new Error('无法识别图片打包数据');
    let rest=script.slice(opening.index+opening[0].length);
    const take=()=>{const parsed=readJsData(rest,true);rest=rest.slice(parsed.length);return parsed.value;};
    const comma=()=>{if(!/^\s*,/.test(rest))throw new Error('打包数据参数无效');rest=rest.replace(/^\s*,\s*/,'');};
    const payload=take();comma();const radix=take();comma();const count=take();comma();const words=take();
    if(typeof payload!=='string'||typeof words!=='string'||!Number.isInteger(radix)||radix<2||radix>62||!Number.isInteger(count)||count<0||count>100000)throw new Error('不支持的打包数据格式');
    if(!/^\.split\(\s*['"]\|['"]\s*\)/.test(rest))throw new Error('图片词典格式无效');
    const dictionary=words.split('|'),alphabet='0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ';
    script=payload.replace(/\b[0-9a-zA-Z]+\b/g,token=>{let number=0;for(const character of token){const digit=alphabet.indexOf(character);if(digit<0||digit>=radix)return token;number=number*radix+digit;if(number>=count)return token;}return dictionary[number]||token;});
  }
  return script;
}

export function assignedData(script,name) {
  if(!/^[A-Za-z_$][\w$]*$/.test(name))throw new Error('无效的数据字段');
  const matches=[...script.matchAll(new RegExp('\\b'+name.replace(/\$/g,'\\$')+'\\s*=\\s*','g'))];
  for(const match of matches.reverse()){
    const rest=script.slice(match.index+match[0].length);
    try{const result=readJsData(rest,true);if(!rest.slice(result.length).trim()||/^[;,)]/.test(rest.slice(result.length).trim()))return result.value;}catch{}
  }
  throw new Error('未找到可静态解析的数据字段：'+name);
}

/** Rebuild the known image-list data protocol, without running loops or function bodies from the site. */
export function imageUrlsData(script) {
  const variables=Object.create(null);
  const declarations=[...script.matchAll(/\b(?:var|let|const)\s+([A-Za-z_$][\w$]*)\s*=\s*/g)];
  for(let pass=0;pass<3;pass++)for(const declaration of declarations){
    const rest=script.slice(declaration.index+declaration[0].length);
    try{const result=readJsData(rest,true,variables);if(/^[;,)]/.test(rest.slice(result.length).trim()))variables[declaration[1]]=result.value;}catch{}
  }
  const prefix=variables.pix,paths=variables.pvalue;
  if(typeof prefix!=='string'||!Array.isArray(paths)||!paths.every(path=>typeof path==='string'))throw new Error('图片列表数据格式已变化');
  const suffix=/\bpix\s*\+\s*pvalue\s*\[\s*i\s*\]\s*\+\s*([^;}]+)/.exec(script)?.[1];
  return paths.map((path,index)=>{
    const query=suffix?readJsData(suffix.trim(),false,{...variables,i:index}):'';
    if(typeof query!=='string')throw new Error('图片签名数据格式无效');
    return (/^https?:/.test(path)?path:prefix+path)+query;
  });
}
