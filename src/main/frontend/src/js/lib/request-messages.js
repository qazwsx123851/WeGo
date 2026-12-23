/**
 * What to tell the reader when a request the page sent did not go through: one wording for
 * htmx's requests (js/htmx-setup.js) and for the ones a page sends itself
 * (lib/page-write.js, the upload in pages/documents.js). Tested in test/request-messages.test.js.
 */

const MESSAGES = {
  401: '登入已過期，請重新登入後再試一次。',
  403: '沒有權限執行這個操作，或登入已過期。請重新整理頁面後再試一次。',
  404: '找不到這筆資料，可能已被其他成員刪除。請重新整理頁面。',
  server: '伺服器發生錯誤，請稍後再試。',
  other: '操作沒有完成，請重新整理頁面後再試一次。',
};

/** No response at all: offline, a timeout, the connection dropped. */
export const NETWORK_ERROR = '網路連線有問題，請檢查連線後再試一次。';

/**
 * @param {number} status the status of a response that is not a success
 * @returns {string} what happened and what to do, for a notification
 */
export function messageForStatus(status) {
  if (MESSAGES[status]) return MESSAGES[status];
  return status >= 500 ? MESSAGES.server : MESSAGES.other;
}
