/**
 * Page-wide behaviour of the form fields of `fragments/ui/form` (components/form.css;
 * docs/ui-design-guide.md, section 6.2).
 *
 * A field with a `maxlength` shows how much of it is used (`[data-field-count]`, written by
 * the server for the value the page arrived with); this keeps the figure right while typing.
 * The figure is for the eye only: the limit itself is the input's own `maxlength`.
 */
export function setupFields() {
  document.addEventListener('input', (event) => {
    const input = event.target;
    if (!input.matches?.('.ui-field__input[maxlength]')) return;
    const count = input.closest('.ui-field')?.querySelector('[data-field-count]');
    if (count) count.textContent = `${input.value.length}/${input.maxLength}`;
  });

  // A form put back to its first values: the figures follow, once the values are back
  document.addEventListener('reset', (event) => {
    const form = event.target;
    setTimeout(() => {
      for (const count of form.querySelectorAll?.('[data-field-count]') ?? []) {
        const input = count.closest('.ui-field')?.querySelector('.ui-field__input[maxlength]');
        if (input) count.textContent = `${input.value.length}/${input.maxLength}`;
      }
    });
  });
}
