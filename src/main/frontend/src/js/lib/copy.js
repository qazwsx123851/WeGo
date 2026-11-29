/**
 * A button that copies what a field holds.
 *
 *   <button type="button" data-copy="invite-link" data-copied="已複製邀請連結">複製</button>
 *   <input id="invite-link" readonly value="https://…">
 *
 * `data-copy` is the id of the field; `data-copied` is what the notification says. When the
 * browser does not let a page write to the clipboard (an old browser, a page not served
 * over https), the field's text is selected instead and the reader is told to copy it
 * themselves: the address is in front of them either way.
 */
/** How long the button shows its tick. */
const DONE_MS = 1600;

/**
 * Copies text to the clipboard.
 *
 * @param {string} text
 * @param {{ writeText?: (text: string) => Promise<void> } | undefined} clipboard navigator.clipboard
 * @returns {Promise<boolean>} whether it was copied
 */
export async function copyText(text, clipboard) {
  if (typeof clipboard?.writeText !== 'function') return false;
  try {
    await clipboard.writeText(text);
    return true;
  } catch {
    return false;
  }
}

/**
 * @param {object} tools what the page shows the result with (given by app.entry.js, so this
 *        module can be loaded without a page)
 * @param {(options: { type: string, title: string, message?: string }) => void} tools.toast
 * @param {(button: HTMLElement, state: 'done' | null) => void} tools.setButtonState
 */
export function setupCopy({ toast, setButtonState }) {
  document.addEventListener('click', async (event) => {
    const button = event.target.closest?.('button[data-copy]');
    if (!button) return;
    const field = document.getElementById(button.dataset.copy);
    if (!(field instanceof HTMLInputElement)) return;

    if (await copyText(field.value, navigator.clipboard)) {
      setButtonState(button, 'done');
      setTimeout(() => {
        if (button.isConnected && button.dataset.state === 'done') setButtonState(button, null);
      }, DONE_MS);
      toast({ type: 'success', title: button.dataset.copied ?? '已複製' });
      return;
    }
    field.focus();
    field.select();
    toast({ type: 'info', title: '已選取，請自己按複製', message: '這個瀏覽器不讓網頁直接複製。' });
  });
}
