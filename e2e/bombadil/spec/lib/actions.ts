/**
 * What Bombadil may do in a zone.
 *
 * Bombadil's own actions click what can be clicked, type into the focused field, scroll,
 * resize and go back and forward. What is added here is added because a part of the
 * product is never reached without it:
 *
 * - a zone keeps to its own pages (see `zoneActions`);
 * - fields the default typing cannot fill get a value: a choice in a <select>, a day, a
 *   time, a pair of dates, a file, an amount. Without them a form with one of those fields
 *   is refused every time it is sent, and only the "refused" half of it is ever seen;
 * - a stop is dragged to another place in its day;
 * - what is folded away under a <summary> is opened;
 * - what has not been clicked yet in a run is clicked before what has: left to chance, a
 *   run spends itself on the controls that are on every page;
 * - a form that is open is filled in and sent: left to chance, a click somewhere else
 *   closes it first, and what a form does when it is accepted is hardly ever seen;
 * - a question that is asked is answered, with either answer: left to chance, a click
 *   beside the dialog closes it, and nothing is ever deleted.
 *
 * The last three only change how likely an action is. Everything stays possible in every
 * state, so the orders nobody thought of are still tried.
 *
 * The values are generated or read from the page (a field's own choices, its `min` and
 * `max`). The few literals are boundary values, and say so.
 */
import { type ActionGenerator } from "@antithesishq/bombadil";
import { isAction } from "@antithesishq/bombadil/actions";
import {
  actions,
  extract,
  registerCustomAction,
  weighted,
  type ActionTemplate,
} from "@antithesishq/bombadil/browser";
import {
  clicks,
  hovers,
  inputs,
  navigation,
  scroll,
  viewports,
  waitOnce,
} from "@antithesishq/bombadil/browser/defaults/actions";
import { files } from "./seed.ts";

// ---------------------------------------------------------------------------------------
// Fields the default typing cannot fill

type Field =
  | { kind: "value"; at: string; values: string[]; refused: string[] }
  | { kind: "dates"; at: string; today: string }
  | { kind: "file"; at: string };

const fields = extract((state) => {
  const found: Field[] = [];
  const shown = (element: Element) => {
    const box = element.getBoundingClientRect();
    return box.width > 0 && box.height > 0;
  };
  const iso = (date: Date) =>
    `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, "0")}-${String(date.getDate()).padStart(2, "0")}`;
  const shifted = (day: string, days: number) => {
    const [year, month, date] = day.split("-").map(Number);
    return iso(new Date(year!, month! - 1, date! + days));
  };
  const today = iso(new Date());

  const candidates = state.document.querySelectorAll(
    "form select, form input[type=date], form input[type=time], form input[type=file], form wego-date-range",
  );
  for (const element of candidates) {
    const id = element.getAttribute("data-testid");
    if (!id) continue;
    const at = `[data-testid="${id}"]`;

    if (element.localName === "wego-date-range") {
      if (shown(element)) found.push({ kind: "dates", at, today });
      continue;
    }
    // The two inputs of a date range are written by the element around them
    if (element.closest("wego-date-range")) continue;

    if (element instanceof HTMLInputElement && element.type === "file") {
      // The field itself is often hidden behind its label: the form has to be on screen
      const form = element.closest("form");
      if (form && shown(form) && !element.disabled) found.push({ kind: "file", at });
      continue;
    }
    if (!shown(element)) continue;

    if (element instanceof HTMLSelectElement) {
      if (element.disabled) continue;
      const other = [...element.options]
        .filter((option) => !option.disabled && option.value !== element.value)
        .map((option) => option.value);
      // At most four of a long list (a currency), spread over it: the first, the last
      // and two in between
      const picked =
        other.length <= 4
          ? other
          : [0, 1, 2, 3].map(
              (step) => other[Math.round((step * (other.length - 1)) / 3)]!,
            );
      if (picked.length > 0)
        found.push({ kind: "value", at, values: picked, refused: [] });
      continue;
    }

    if (element instanceof HTMLInputElement && element.type === "date") {
      const { min, max, value } = element;
      const inside = [today, min, max].filter(
        (day, index, all) =>
          day !== "" &&
          day !== value &&
          all.indexOf(day) === index &&
          (min === "" || day >= min) &&
          (max === "" || day <= max),
      );
      // The day before the first one the field allows: the form should say no
      const outside = min === "" ? [] : [shifted(min, -1)];
      found.push({ kind: "value", at, values: inside, refused: outside });
      continue;
    }

    if (element instanceof HTMLInputElement && element.type === "time") {
      // The two ends of a day and an ordinary time
      const times = ["00:00", "09:30", "23:59"].filter(
        (time) => time !== element.value,
      );
      found.push({ kind: "value", at, values: times, refused: [] });
    }
  }
  return found;
});

const setValue = registerCustomAction(
  "setValue",
  async (document, _window, at: string, value: string) => {
    const field = [
      ...document.querySelectorAll<HTMLInputElement | HTMLSelectElement>(at),
    ].find((element) => element.getBoundingClientRect().width > 0);
    if (!field) throw new Error(`No field on screen at ${at}`);
    field.focus();
    field.value = value;
    field.dispatchEvent(new Event("input", { bubbles: true }));
    field.dispatchEvent(new Event("change", { bubbles: true }));
  },
);

/** The way picking two days on the calendar of <wego-date-range> ends */
const setDates = registerCustomAction(
  "setDates",
  async (document, _window, at: string, start: string, end: string) => {
    const range = document.querySelector<
      HTMLElement & { value: { start: string; end: string } | null }
    >(at);
    if (!range) throw new Error(`No date range at ${at}`);
    range.value = { start, end };
  },
);

const emptyField = registerCustomAction(
  "emptyField",
  async (document, _window) => {
    const field = document.activeElement;
    if (
      !(
        field instanceof HTMLInputElement ||
        field instanceof HTMLTextAreaElement
      )
    ) {
      throw new Error("No field has the focus");
    }
    field.value = "";
    field.dispatchEvent(new Event("input", { bubbles: true }));
    field.dispatchEvent(new Event("change", { bubbles: true }));
  },
);

function shiftedDay(day: string, days: number): string {
  const [year, month, date] = day.split("-").map(Number);
  const moved = new Date(year!, month! - 1, date! + days);
  return `${moved.getFullYear()}-${String(moved.getMonth() + 1).padStart(2, "0")}-${String(moved.getDate()).padStart(2, "0")}`;
}

const accepted = actions(() =>
  (fields.current ?? []).flatMap((field): ActionTemplate[] => {
    switch (field.kind) {
      case "value":
        return field.values.map((value) => setValue(field.at, value));
      case "dates":
        // From today, from next week, and a trip of one day
        return [
          setDates(field.at, field.today, shiftedDay(field.today, 2)),
          setDates(
            field.at,
            shiftedDay(field.today, 7),
            shiftedDay(field.today, 9),
          ),
          setDates(
            field.at,
            shiftedDay(field.today, 30),
            shiftedDay(field.today, 30),
          ),
        ];
      case "file":
        return [
          { SetFileInputFiles: { selector: field.at, files: [files.picture] } },
        ];
    }
  }),
);

/** What a form should say no to: a day outside the trip, a file that is not a document */
const refused = actions(() =>
  (fields.current ?? []).flatMap((field): ActionTemplate[] => {
    switch (field.kind) {
      case "value":
        return field.refused.map((value) => setValue(field.at, value));
      case "file":
        return [
          { SetFileInputFiles: { selector: field.at, files: [files.text] } },
        ];
      default:
        return [];
    }
  }),
);

// ---------------------------------------------------------------------------------------
// Amounts

const focused = extract((state) => {
  const field = state.document.activeElement;
  if (
    !(field instanceof HTMLInputElement || field instanceof HTMLTextAreaElement)
  ) {
    return null;
  }
  return {
    // An amount is a text field that asks for the number keys (fragments/ui/amount)
    amount:
      field instanceof HTMLInputElement &&
      field.type === "text" &&
      (field.inputMode === "decimal" || field.inputMode === "numeric"),
    filled: field.value !== "",
  };
});

const typingAnAmount = () => focused.current?.amount === true;

const amounts: ActionGenerator<ActionTemplate> = weighted([
  [6, { TypeText: { text: { Regexp: "[1-9][0-9]{0,4}" } } }],
  [2, { TypeText: { text: { Regexp: "[0-9]{1,3}\\.[0-9]{1,2}" } } }],
  // Not an amount: the field or the form should say so
  [1, { TypeText: { text: { Text: [1, 20] } } }],
  [1, { PressKey: { code: 9 } }],
  [1, { PressKey: { code: 13 } }],
]);

/**
 * Typing adds to what a field holds, so a field that was given something it refuses stays
 * refused. Emptying it lets a later value stand on its own.
 */
const startOver = actions(() =>
  focused.current?.filled ? [emptyField()] : [],
);

// ---------------------------------------------------------------------------------------
// Dragging a stop to another place in its day (<wego-sortable>)

const grips = extract((state) =>
  [...state.document.querySelectorAll("[data-sortable-handle]")]
    .map((grip) => grip.getBoundingClientRect())
    .filter(
      (box) =>
        box.width > 0 &&
        box.top >= 0 &&
        box.bottom <= state.window.innerHeight,
    )
    .map((box) => ({
      x: box.left + box.width / 2,
      y: box.top + box.height / 2,
    })),
);

const drags = actions(() => {
  const points = grips.current ?? [];
  const moves: ActionTemplate[] = [];
  for (let from = 0; from < points.length; from++) {
    for (const to of [from - 1, from + 1]) {
      if (to < 0 || to >= points.length) continue;
      moves.push({
        MouseDrag: {
          from: points[from]!,
          to: points[to]!,
          steps: [4, 12],
          delayMillis: [10, 40],
        },
      });
    }
  }
  return moves;
});

// ---------------------------------------------------------------------------------------
// Widths

/**
 * Bombadil's own widths are the ones around the breakpoints of the stylesheet. The design
 * guide also names widths every page is to be looked at in (docs/ui-design-guide.md,
 * "必測寬度"): the ones below are those no breakpoint is near.
 */
const namedWidths = actions(() =>
  [320, 390, 1440].map((width) => ({ SetViewport: { width, height: 768 } })),
);

// ---------------------------------------------------------------------------------------
// What has not been clicked yet in this run

/**
 * The `data-testid`s clicked so far in this run.
 *
 * Bombadil does not tell a specification which action it chose, so the page keeps count:
 * a listener notes every click, in the tab's session storage (a run has a tab of its own,
 * and the storage outlives the pages loaded in it). The product reads neither the
 * listener nor the key.
 */
const tried = extract((state) => {
  const key = "bombadil:tried";
  const store = state.window.sessionStorage;
  const read = (): string[] => JSON.parse(store.getItem(key) ?? "[]");
  const page = state.window as unknown as { bombadilListens?: boolean };
  if (!page.bombadilListens) {
    page.bombadilListens = true;
    state.document.addEventListener(
      "click",
      (event) => {
        // Every id on the way up: the click lands on what is in front, and the control
        // that was meant may be around it
        const ids = event
          .composedPath()
          .filter((node): node is Element => node instanceof Element)
          .map((element) => element.getAttribute("data-testid"))
          .filter((id): id is string => id !== null);
        const all = read();
        const added = ids.filter((id) => !all.includes(id));
        if (added.length > 0) store.setItem(key, JSON.stringify([...all, ...added]));
      },
      true,
    );
  }
  return read();
}).setStateKeyBehavior("excluded");

// ---------------------------------------------------------------------------------------
// A form that is open

type Box = { left: number; top: number; right: number; bottom: number };

/**
 * The form of the sheet or dialog that is open: where its fields that still say no are
 * (a required one that is empty, a value the field refuses), and where its button is.
 */
const openForm = extract((state) => {
  const boxOf = (element: Element): Box | null => {
    const box = element.getBoundingClientRect();
    // Its middle is on screen: that is where a click on it lands
    const middle = (box.top + box.bottom) / 2;
    const onScreen =
      box.width > 0 &&
      box.height > 0 &&
      middle >= 0 &&
      middle <= state.window.innerHeight;
    return onScreen
      ? { left: box.left, top: box.top, right: box.right, bottom: box.bottom }
      : null;
  };
  const forms = [
    ...state.document.querySelectorAll<HTMLFormElement>(
      "[data-open] form, dialog[open] form",
    ),
  ].filter((candidate) => candidate.getBoundingClientRect().height > 0);
  // A sheet may hold several (the members): the one being filled in, then one that
  // still says no, then the first
  const form =
    forms.find((candidate) =>
      candidate.contains(state.document.activeElement),
    ) ??
    forms.find((candidate) => candidate.querySelector(":invalid") !== null) ??
    forms[0];
  if (!form) return null;

  const refusing = [
    ...form.querySelectorAll<HTMLElement>(
      "input:invalid, textarea:invalid, select:invalid",
    ),
  ];
  const send =
    form.querySelector("button[type=submit]:not([disabled])") ??
    (form.id
      ? state.document.querySelector(
          `button[type=submit][form="${form.id}"]:not([disabled])`,
        )
      : null);
  const focus = state.document.activeElement;
  return {
    // A file field is hidden behind its label: there is nothing of it to click, and it
    // is given its file directly
    files: refusing
      .filter(
        (field) => field instanceof HTMLInputElement && field.type === "file",
      )
      .map((field) => field.getAttribute("data-testid"))
      .filter((id): id is string => id !== null)
      .map((id) => `[data-testid="${id}"]`),
    refusing: refusing.length,
    // Those that can be clicked now; one further down comes into reach by scrolling
    fields: refusing.map(boxOf).filter((box): box is Box => box !== null),
    send: send ? boxOf(send) : null,
    focusRefuses: focus !== null && refusing.includes(focus as HTMLElement),
  };
}).setStateKeyBehavior("excluded");

/** A place in an action is a number, or a span of numbers one is drawn from */
const middle = (at: number | [number, number]) =>
  typeof at === "number" ? at : (at[0] + at[1]) / 2;

const within = (
  point: { x: number | [number, number]; y: number | [number, number] },
  box: Box,
) =>
  middle(point.x) >= box.left &&
  middle(point.x) <= box.right &&
  middle(point.y) >= box.top &&
  middle(point.y) <= box.bottom;

/** The field with the focus is one the open form still says no to */
const fillingAGap = () => openForm.current?.focusRefuses === true;

// ---------------------------------------------------------------------------------------
// What is folded away

/**
 * The <summary> of a <details> is none of the things Bombadil clicks by itself, so what
 * is folded away under one (adding a person without an account) is never opened.
 */
const folds = extract((state) =>
  // Only what is still closed: pressing it again would fold it away again
  [...state.document.querySelectorAll("details:not([open]) > summary[data-testid]")]
    .filter((summary) => {
      const box = summary.getBoundingClientRect();
      return (
        box.width > 0 &&
        box.top >= 0 &&
        box.bottom <= state.window.innerHeight
      );
    })
    .map((summary) => `[data-testid="${summary.getAttribute("data-testid")}"]`),
);

const fold = registerCustomAction(
  "fold",
  async (document, _window, at: string) => {
    const summary = document.querySelector<HTMLElement>(at);
    if (!summary) throw new Error(`No summary at ${at}`);
    summary.click();
  },
);

const foldings = actions(() => (folds.current ?? []).map((at) => fold(at)));

// ---------------------------------------------------------------------------------------
// A question that is being asked

/** Where the two answers of the dialog that is open are (fragments/ui/dialog, WeGo.ui.confirm) */
const question = extract((state) => {
  const answers = state.document.querySelector(
    "wego-dialog[data-state=open] .ui-dialog__actions",
  );
  if (!answers) return null;
  const box = answers.getBoundingClientRect();
  return box.width > 0 && box.height > 0
    ? { left: box.left, top: box.top, right: box.right, bottom: box.bottom }
    : null;
}).setStateKeyBehavior("excluded");

// ---------------------------------------------------------------------------------------
// A zone

/**
 * Ends the session a zone was given (signing out) or leaves the server (signing in with
 * Google): after either, the rest of a run is spent on the public pages.
 */
const ENDS_THE_SESSION = ["auth-logout", "auth-google-login"];

function pathOf(href: string): string {
  return href.replace(/^[a-z][a-z0-9+.-]*:\/\/[^/]+/i, "").replace(/[?#].*$/, "");
}

/**
 * The actions of a zone: everything above, with clicks kept to the zone.
 *
 * `stay` says which pages are the zone's: a link to any other page is not followed, so
 * the run's time goes to the part of the product the zone is about (the other parts have
 * zones of their own). `never` names, by `data-testid`, what would take away what the
 * zone starts from, such as deleting its trip. Neither is to be used to avoid a violation.
 */
export function zoneActions(zone: {
  stay: (path: string) => boolean;
  never?: string[];
}): ActionGenerator<ActionTemplate> {
  const never = [...ENDS_THE_SESSION, ...(zone.never ?? [])];
  const inZone = clicks.filter((action) => {
    if (!isAction(action, "Click")) return true;
    const { testId, href } = action.Click.fingerprint;
    if (testId !== null && never.includes(testId)) return false;
    return href === null || href.startsWith("#") || zone.stay(pathOf(href));
  });

  const notTriedYet = inZone.filter((action) => {
    if (!isAction(action, "Click")) return false;
    const { testId } = action.Click.fingerprint;
    return testId !== null && !(tried.current ?? []).includes(testId);
  });

  // A field that still says no; once none does, the button that sends the form
  const nextInTheForm = inZone.filter((action) => {
    const form = openForm.current;
    if (!form || !isAction(action, "Click")) return false;
    const { point } = action.Click;
    if (form.refusing > 0) return form.fields.some((box) => within(point, box));
    return form.send !== null && within(point, form.send);
  });

  const aFileForTheForm = actions(() =>
    (openForm.current?.files ?? []).map(
      (at): ActionTemplate => ({
        SetFileInputFiles: { selector: at, files: [files.picture] },
      }),
    ),
  );

  // 取消 or the answer that goes through with it
  const anAnswer = inZone.filter((action) => {
    const answers = question.current;
    return (
      answers != null &&
      isAction(action, "Click") &&
      within(action.Click.point, answers)
    );
  });

  return weighted([
    [100, inZone],
    [120, notTriedYet],
    [300, nextInTheForm],
    [300, aFileForTheForm],
    [300, anAnswer],
    [200, inputs.when(() => fillingAGap() && !typingAnAmount())],
    [200, amounts.when(() => fillingAGap() && typingAnAmount())],
    [60, inputs.when(() => !typingAnAmount())],
    [60, amounts.when(typingAnAmount)],
    [40, accepted],
    [5, refused],
    [5, startOver],
    [10, drags],
    [60, foldings],
    [10, hovers],
    [40, scroll],
    [10, navigation],
    [5, viewports],
    [3, namedWidths],
    [1, waitOnce],
  ]);
}
