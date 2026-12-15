const isElement = (value) => value && typeof value.select === "function";
const present = (values) =>
  values.filter(
    (value) => value !== undefined && value !== null && value !== "",
  );

function descendants(value) {
  if (!value || typeof value !== "object") return [];
  const children = Object.values(value);
  return children.flatMap((child) => [child, ...descendants(child)]);
}

function jsonValues(path, input) {
  let value = input;
  if (typeof value === "string") {
    try {
      value = JSON.parse(value);
    } catch {
      return [];
    }
  }
  const expression = path
    .replace(/^\$/, "")
    .replace(/\[['"]([^'"\]]+)['"]\]/g, ".$1");
  if (/[?:,]/.test(expression))
    throw new Error(`JSONPath 条件需要单站适配：${path}`);
  const tokens = expression.match(/\.\.|\*|\[\d+\]|[^.\[\]]+/g) ?? [];
  let values = [value];
  let recursive = false;
  for (const token of tokens) {
    if (token === "..") {
      recursive = true;
      continue;
    }
    const candidates = recursive
      ? values.flatMap((item) => [item, ...descendants(item)])
      : values;
    recursive = false;
    if (token === "*") {
      values = candidates.flatMap((item) =>
        item && typeof item === "object" ? Object.values(item) : [],
      );
    } else {
      const key = token.replace(/^\[|\]$/g, "");
      values = candidates.map((item) => item?.[key]);
    }
    values = present(values);
  }
  return values;
}

function cssToken(token) {
  const match = /^(class|id|tag)\.(.+?)(?:\.(-?\d+))?$/.exec(token);
  if (!match) return { selector: token };
  const [, kind, name, position] = match;
  const selector =
    kind === "class"
      ? `.${name.trim().split(/\s+/).join(".")}`
      : kind === "id"
        ? `#${name}`
        : name;
  return {
    selector,
    position: position === undefined ? undefined : Number(position),
  };
}

function selectPath(path, context, elements) {
  const clean = path.replace(/^@(?:json|css|xpath):/i, "");
  if (clean.includes('&&')) {
    if (elements) return clean.split('&&').flatMap(part => selectPath(part, context, true));
    const joined = clean.split('&&').flatMap(part => selectPath(part, context, elements)).map(item => isElement(item) ? item.text() : String(item)).filter(Boolean).join('\n');
    return joined ? [joined] : [];
  }
  if (elements && /(?<!&)&(?!&)/.test(clean)) return clean.split(/(?<!&)&(?!&)/).flatMap(part => selectPath(part, context, true));
  const xpath =
    /^@xpath:/i.test(path) ||
    /^\/(?:html|body|div)(?:\/|\[)/i.test(clean) ||
    /^\/\/[a-z]+(?:\/|\[)/i.test(clean);
  if (xpath) throw new Error("XPath 规则需要单站适配");
  if (clean.startsWith("$")) return jsonValues(clean, context.value);
  if (/^https?:\/\//.test(clean) || clean.startsWith("/")) {
    return [
      clean.replace(/\{([^{}]+)\}/g, (_, field) =>
        String(evaluateRule(field, context)[0] ?? ""),
      ),
    ];
  }
  if (!isElement(context.value)) {
    if (!clean) return [context.value];
    return jsonValues(`$.${clean}`, context.value);
  }

  let values = [context.value];
  const tokens = clean.split("@").filter(Boolean);
  for (let index = 0; index < tokens.length; index++) {
    const token = tokens[index];
    const last = index === tokens.length - 1;
    if (token === "text" || token === "html") {
      values = values.map((value) =>
        isElement(value) ? value[token]() : value,
      );
    } else if (
      last &&
      !elements &&
      !/^(?:class|id|tag)\./.test(token) &&
      !/[ .#>:\[]/.test(token)
    ) {
      values = values.map((value) =>
        isElement(value) ? value.attr(token) : value?.[token],
      );
    } else {
      const { selector, position } = cssToken(token);
      values = values.flatMap((value) => {
        if (!isElement(value)) return [];
        const selected = value.select(selector);
        return position === undefined ? selected : [selected.at(position)];
      });
    }
    values = present(values);
  }
  return values;
}

function runScript(script, values, context) {
  const result = values.length === 1 ? values[0] : values;
  const input = isElement(result) ? result.html() : result;
  const java = {
    put: (key, value) => ((context.state ??= {})[key] = value),
    get: (key) => context.state?.[key] ?? '',
    atob: (value) => base64.decode(String(value)),
    md5Encode: (value) => crypto.md5(String(value)),
    getString: (rule) => String(evaluateRule(rule, context)[0] ?? ""),
    fns: { diableList: [] },
  };
  // The shared title suffix only consults the archived app's global title list.
  // Source visibility is configured by Matane. Preserve the title expression that precedes it.
  if (
    script.startsWith(
      "java.fns.diableList=java.fns.diableList||JSON.parse(java.ajax(",
    )
  )
    return present(values);
  if (/\bjava\.(?:ajax|aJax|fetch|curl|postForm|getHostObj)\b/.test(script)) {
    throw new Error("该规则包含皮皮喵同步网络调用，需要迁移到异步站点接口");
  }
  const execute = new Function(
    "result",
    "html",
    "baseUrl",
    "host",
    "java",
    "searchPage",
    "searchKey",
    "key",
    "page",
    `return eval(${JSON.stringify((context.library || '') + '\n' + script)})`,
  );
  const value = execute(
    input,
    context.body,
    context.url,
    context.origin,
    java,
    context.page ?? 1,
    context.query ?? "",
    context.query ?? "",
    context.page ?? 1,
  );
  return present(Array.isArray(value) ? value : [value]);
}

export function templateValue(expression, context) {
  return runScript(expression, [context.body], context)[0];
}

/** Evaluates legacy selectors against the current row or response, inside Matane's sandbox. */
export function evaluateRule(rule, context, elements = false) {
  if (!rule) return [];
  let text = String(rule).trim();
  text = text.replace(/@put:\{((?:"(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*'|[^}])*)\}/gi, (_, fields) => {
    const pairs = fields.match(/(?:"(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*'|[^,])+/g) ?? [];
    for (const pair of pairs) {
      const colon = pair.indexOf(':');
      if (colon < 0) continue;
      const key = pair.slice(0, colon).trim().replace(/^['"]|['"]$/g, '');
      let expression = pair.slice(colon + 1).trim();
      if (expression.startsWith('"')) { try { expression = JSON.parse(expression); } catch {} }
      else if (expression.startsWith("'")) expression = expression.slice(1, -1);
      (context.state ??= {})[key] = evaluateRule(expression, context)[0] ?? '';
    }
    return '';
  });
  text = text.replace(/@get:\{([^}]+)\}/gi, (_, key) => String(context.state?.[key.trim()] ?? ''));
  text = text.split(/@Header:/i)[0];
  if (/^<js>/i.test(text))
    return runScript(
      text.replace(/^<js>|<\/js>$/gi, ""),
      [context.body],
      context,
    );
  if (/^\$function\s+(\w+)/.test(text)) {
    const functionName = /^\$function\s+(\w+)/.exec(text)[1];
    return runScript(
      `${text.slice(1)}; ${functionName}()`,
      [context.body],
      context,
    );
  }
  if (/^\{\{[\s\S]*\}\}$/.test(text)) {
    const resolved = runScript(text.slice(2, -2), [context.body], context)[0];
    return resolved ? evaluateRule(String(resolved), context, elements) : [];
  }
  const reverse = text.startsWith("-");
  if (reverse) text = text.slice(1);
  const scriptAt = text.search(/@js:/i);
  const script = scriptAt >= 0 ? text.slice(scriptAt + 4) : undefined;
  if (script !== undefined) text = text.slice(0, scriptAt);
  const withoutHeaders = text.split(/@Header:/i)[0];
  const [path, pattern, replacement = ""] = /^@css:|^#/.test(withoutHeaders)
    ? [withoutHeaders]
    : withoutHeaders.split("#");
  let values = [];
  if (!path && script !== undefined) {
    values = [context.body];
  } else {
    for (const alternative of path.split(/\|\|?/)) {
      values = selectPath(alternative, context, elements);
      if (values.length) break;
    }
  }
  if (pattern)
    values = values.map((value) =>
      String(value).replace(new RegExp(pattern, "g"), replacement),
    );
  if (script !== undefined)
    values = runScript(
      script,
      values.length ? values : [context.body],
      context,
    );
  if (reverse) values.reverse();
  return values;
}

export function responseContext(body, url, origin) {
  let value = body;
  try {
    value = JSON.parse(body);
  } catch {
    value = html.load(body, { baseUrl: url });
  }
  return { value, body, url, origin };
}
