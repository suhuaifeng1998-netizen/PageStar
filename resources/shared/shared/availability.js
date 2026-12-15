/** Only explicit availability gates change classification; a 404 or empty parser result is not a removal. */
export function availabilityError(message) {
  const value = String(message || '').replace(/\s+/g, ' ').trim();
  const commentOnly = /评论|評論|留言|弹幕|彈幕/.test(value) && !/阅读|閱讀|章节|章節|正文/.test(value);
  const name = /(?:停止|终止|不再提供).{0,12}(?:在线|線上|在线漫画|線上漫畫)?阅读|停止.{0,12}閱[讀览]|(?:作品|漫画|漫畫|章节|章節)(?:已经|已經|已)(?:下架|移除)|(?:因|由于|由於).{0,10}(?:版权|版權).{0,20}(?:下架|删除|刪除|停止|移除)/.test(value)
    ? 'ContentRemovedError'
    : !commentOnly && /(?:请先|請先|必须|必須|需要|请|請).{0,5}(?:登录|登陆|登入).{0,12}(?:阅读|閱讀|查看|继续|繼續|访问|訪問)/.test(value)
      ? 'LoginRequiredError'
      : /(?:请|請|需要|完成).{0,10}(?:验证码|驗證碼|人机验证|人機驗證)|(?:captcha|human verification) required/i.test(value)
        ? 'VerificationRequiredError' : null;
  return name ? Object.assign(new Error(value.slice(0, 300)), { name }) : null;
}

export function assertDocumentAvailable(root, body, { fallback = false } = {}) {
  // These containers describe the document's availability, unlike synopsis or comment text.
  const notice = root.selectFirst('.warning-bar, .error-message, #error-message, .reader-error, .chapter-warning, .content-removed');
  const error = availabilityError(notice?.text());
  if (error) throw error;
  if (root.selectFirst('#code-div')) throw Object.assign(new Error('网站要求完成验证码后重试'), { name: 'VerificationRequiredError' });
  if (!fallback) return;
  // The caller only enables this after its normal title/list/chapter/page parser returned nothing.
  const text = String(body || '').replace(/<script\b[^>]*>[\s\S]*?<\/script>/gi, ' ')
    .replace(/<style\b[^>]*>[\s\S]*?<\/style>/gi, ' ').replace(/<[^>]+>/g, ' ').replace(/\s+/g, ' ').trim();
  if (text.length > 500) return;
  const gate = availabilityError(text);
  if (gate) throw gate;
}
