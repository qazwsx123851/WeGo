#!/usr/bin/env node
/**
 * Says what a Bombadil campaign found and what it reached. run.mjs calls it; to read a
 * campaign again:
 *
 *   node bombadil/coverage.mjs bombadil/out/<the campaign's folder>
 *
 * Three questions, each answered from what was recorded rather than from what the
 * specifications intend:
 *
 * 1. Was a rule violated? From the traces. Each violation comes with the commands to look
 *    at it and to play it again.
 * 2. Which routes were asked for? Every `@GetMapping`, `@PostMapping` … of the web
 *    controllers, against the requests the server answered during the zones (its request
 *    log). A route nobody asked for is a part of the product the campaign did not test.
 * 3. Which controls were used? By `data-testid`: what the templates have, what was on
 *    screen in some state, and what Bombadil acted on.
 *
 * "Reached" is not "checked": a page that was walked through was only held to the rules
 * of spec/lib/properties.ts.
 *
 * Writes report.md into the campaign's folder and prints it. Deletes the traces of runs
 * in which nothing was violated (they are large) unless --keep-traces is given.
 *
 * Exits with 2 when a rule was violated, and with 0 otherwise.
 */
import { spawn } from 'node:child_process';
import { existsSync, readdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { createInterface } from 'node:readline';
import { dirname, join, relative, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const HERE = dirname(fileURLToPath(import.meta.url));
const E2E = resolve(HERE, '..');
const ROOT = resolve(E2E, '..');
const CONTROLLERS = join(ROOT, 'src/main/java/com/wego/controller');
const TEMPLATES = join(ROOT, 'src/main/resources/templates');

/**
 * Routes the campaign is not expected to ask for, each with the reason. They are listed in
 * the report under their own heading, so that "not reached" only holds what could have
 * been. A route belongs here only when a zone cannot get to it by design; the reason says
 * where it is tested instead.
 */
const NOT_EXPECTED = [
  ['GET /dev/ui', 'the component gallery: not a page of the product, and not linked from one'],
  ['GET /dashboard', 'only redirects to /trips; nothing links to it'],
  ['GET /invite/{token}', 'joining a trip takes a second person with an invite link (member.spec.ts)'],
  ['POST /invite/{token}/accept', 'joining a trip takes a second person with an invite link (member.spec.ts)'],
  ['POST /trips/{tripId}/members/leave', 'kept out of the viewer zone: having left, its trip cannot be opened (member.spec.ts)'],
  ['GET /share', 'the page a share link that was stopped leads to; no zone has such a link (share.spec.ts)'],
  ['GET /error', 'where the server sends a request it could not answer: reached from inside, and the log has the address that was asked for (public-pages.spec.ts)'],
  ['GET /trips/{tripId}/expenses/new', 'the same form as …/expenses/create, which is the address the pages link to (ExpenseWebControllerTest)'],
  ['GET /trips/{tripId}/personal-expenses', 'the sample trip\'s address for the page: here it only redirects, and nothing links to it (PersonalExpenseWebControllerTest)'],
];

// ---------------------------------------------------------------------------------------
// The routes the controllers declare

function javaFiles(dir) {
  return readdirSync(dir, { withFileTypes: true }).flatMap((entry) =>
    entry.isDirectory() ? javaFiles(join(dir, entry.name)) : entry.name.endsWith('.java') ? [join(dir, entry.name)] : []
  );
}

/** The paths and the `params` of one mapping annotation's arguments */
function mappingArguments(text) {
  const params = (text.match(/\bparams\s*=\s*"([^"]*)"/) ?? [])[1] ?? null;
  // What is left once the attributes that are not paths are gone holds the paths
  const paths = [...text.replace(/\b(params|produces|consumes|headers|name)\s*=\s*(\{[^}]*\}|"[^"]*"|[\w.]+)/g, '').matchAll(/"([^"]*)"/g)].map((m) => m[1]);
  return { paths: paths.length > 0 ? paths : [''], params };
}

/** Every route of the web controllers: `{ method, pattern, params, file }` */
function declaredRoutes() {
  const routes = [];
  for (const file of javaFiles(join(CONTROLLERS, 'web'))) {
    const source = readFileSync(file, 'utf8').replace(/\/\*[\s\S]*?\*\/|\/\/.*$/gm, '');
    const classAt = source.search(/\b(class|interface)\s+\w+/);
    const head = source.slice(0, classAt);
    const base = (head.match(/@RequestMapping\(([^)]*)\)/) ?? [])[1];
    const bases = base === undefined ? [''] : mappingArguments(base).paths;
    const mapping = /@(Get|Post|Put|Delete|Patch|Request)Mapping(?:\(((?:[^()"]|"[^"]*")*)\))?/g;
    for (const found of source.slice(classAt).matchAll(mapping)) {
      const { paths, params } = mappingArguments(found[2] ?? '');
      // A method-level @RequestMapping answers every method (the error page): counted as GET
      const method = found[1] === 'Request' ? 'GET' : found[1].toUpperCase();
      for (const start of bases) {
        for (const path of paths) {
          const pattern = (start + path).replace(/\/+$/, '') || '/';
          routes.push({ method, pattern, params, file: relative(ROOT, file) });
        }
      }
    }
  }
  const seen = new Set();
  return routes.filter((route) => {
    const key = `${route.method} ${route.pattern} ${route.params ?? ''}`;
    if (seen.has(key)) return false;
    seen.add(key);
    return true;
  });
}

function matcher(pattern) {
  const source = pattern
    .split('/')
    .map((part) => (/^\{.*\}$/.test(part) ? '[^/]+' : part.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')))
    .join('/');
  return new RegExp(`^${source}/?$`);
}

/** The route a request is answered by: among those that fit, the one with the most fixed parts */
function routeOf(routes, method, path, query) {
  let best = null;
  for (const route of routes) {
    if (route.method !== method || !route.matches.test(path)) continue;
    if (route.params && !query.split('&').includes(route.params)) continue;
    const fixed = route.pattern.split('/').filter((part) => part && !part.startsWith('{')).length + (route.params ? 1 : 0);
    if (!best || fixed > best.fixed) best = { route, fixed };
  }
  return best?.route ?? null;
}

// ---------------------------------------------------------------------------------------
// The ids the templates have

function templateIds() {
  const ids = new Set();
  const walk = (dir) => {
    for (const entry of readdirSync(dir, { withFileTypes: true })) {
      if (entry.isDirectory()) walk(join(dir, entry.name));
      else if (entry.name.endsWith('.html')) {
        const text = readFileSync(join(dir, entry.name), 'utf8');
        // Written out (data-testid="x") or handed to a fragment (testid='x'); an id put
        // together from a value (|row-${id}|) cannot be known here and is left out
        for (const found of text.matchAll(/\b(?:data-testid|testid|testId)\s*=\s*["']([a-z0-9][a-z0-9-]*)["']/g)) ids.add(found[1]);
      }
    }
  };
  walk(TEMPLATES);
  return ids;
}

// ---------------------------------------------------------------------------------------
// The traces

function readTrace(file, each) {
  return new Promise((done, failed) => {
    const child = spawn(join(HERE, 'node_modules', '.bin', 'bombadil'), ['trace', file, '--json'], { cwd: E2E, stdio: ['ignore', 'pipe', 'ignore'] });
    const lines = createInterface({ input: child.stdout });
    lines.on('line', (line) => {
      try {
        each(JSON.parse(line));
      } catch {
        // not a state
      }
    });
    child.on('error', failed);
    child.on('exit', () => done());
  });
}

/** The values a violation was decided on, wherever they sit in its tree */
function snapshotsOf(violation, found = new Map()) {
  if (Array.isArray(violation)) violation.forEach((item) => snapshotsOf(item, found));
  else if (violation && typeof violation === 'object') {
    if (Array.isArray(violation.snapshots)) {
      for (const snapshot of violation.snapshots) found.set(snapshot.name, snapshot.value);
    }
    Object.values(violation).forEach((value) => snapshotsOf(value, found));
  }
  return found;
}

const ID = /[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}/g;
const brief = (value) => JSON.stringify(value).replace(ID, ':id');

function idsActedOn(action) {
  if (!action || typeof action !== 'object') return [];
  const [kind, detail] = Object.entries(action)[0];
  if (detail?.fingerprint?.test_id) return [detail.fingerprint.test_id];
  const selector = kind === 'SetFileInputFiles' ? detail.selector : kind === 'Custom' ? detail.arguments?.[0] : null;
  const id = typeof selector === 'string' ? selector.match(/data-testid="([^"]+)"/) : null;
  return id ? [id[1]] : [];
}

// ---------------------------------------------------------------------------------------

async function main() {
  const args = process.argv.slice(2);
  const run = resolve(args.find((arg) => !arg.startsWith('--')) ?? '');
  const keepTraces = args.includes('--keep-traces');
  if (!existsSync(join(run, 'zones.json'))) throw new Error(`No campaign in ${run} (zones.json is missing)`);
  const { origin, zones, readersTripChanged = [] } = JSON.parse(readFileSync(join(run, 'zones.json'), 'utf8'));

  const routes = declaredRoutes().map((route) => ({ ...route, matches: matcher(route.pattern), asked: new Map(), zones: new Set() }));
  const notExpected = new Map(NOT_EXPECTED);

  // The requests the server answered, zone by zone
  const log = existsSync(join(run, 'access.log')) ? readFileSync(join(run, 'access.log')) : Buffer.alloc(0);
  const serverErrors = [];
  for (const zone of zones) {
    const lines = log.subarray(zone.requests[0], zone.requests[1]).toString('utf8').split('\n');
    zone.asked = 0;
    for (const line of lines) {
      const found = line.match(/^([A-Z]+) (\d{3}) (\S+) (?:-|\?(\S*))$/);
      if (!found) continue;
      const [, method, status, path, query = ''] = found;
      zone.asked++;
      const route = routeOf(routes, method, path, query);
      if (route) {
        route.asked.set(status, (route.asked.get(status) ?? 0) + 1);
        route.zones.add(zone.name);
      }
      const where = `${method} ${path.replace(ID, ':id')}`;
      if (status >= '500') serverErrors.push({ zone: zone.name, status, where });
    }
  }

  // The traces
  const offered = new Set();
  const acted = new Set();
  const violations = [];
  const traces = readdirSync(run).filter((name) => /-\d+\.bin$/.test(name)).sort();
  for (const zone of zones) {
    zone.states = 0;
    zone.runs = 0;
    zone.pages = new Set();
  }
  for (const name of traces) {
    const zone = zones.find((candidate) => name.startsWith(`${candidate.name}-`));
    if (!zone) continue;
    zone.runs++;
    const seen = new Set();
    await readTrace(join(run, name), (record) => {
      const state = record.metadata?.state;
      if (!state) return;
      zone.states++;
      const url = state.url.startsWith(origin) ? state.url.slice(origin.length) : state.url;
      zone.pages.add(url.replace(/[?#].*$/, '').replace(ID, ':id'));
      for (const id of idsActedOn(record.metadata.action)) acted.add(id);
      for (const snapshot of record.metadata.snapshots ?? []) {
        if (snapshot.name === 'offered') snapshot.value.forEach((id) => offered.add(id));
      }
      for (const violation of record.metadata.violations ?? []) {
        // The first state of a run in which a rule is broken is the one to look at
        if (seen.has(violation.name)) continue;
        seen.add(violation.name);
        violations.push({
          zone: zone.name,
          rule: violation.name,
          trace: name,
          state: record.index,
          url: url.replace(ID, ':id'),
          action: brief(record.metadata.action ?? null).slice(0, 160),
          values: [...snapshotsOf(violation.violation)].map(([key, value]) => `${key} = ${brief(value).slice(0, 300)}`),
        });
      }
    });
    zone.violated = (zone.violated ?? 0) + seen.size;
    if (seen.size === 0 && !keepTraces) rmSync(join(run, name));
  }

  // The report
  const out = [];
  const line = (text = '') => out.push(text);
  const inFolder = (name) => relative(E2E, join(run, name));

  line(`# Bombadil campaign ${relative(join(HERE, 'out'), run)}`);
  line();
  line('| zone | time | runs | states | pages | requests | rules violated |');
  line('|------|-----:|-----:|-------:|------:|---------:|---------------:|');
  for (const zone of zones) {
    const ran = zone.exit === 0 || zone.exit === 2;
    line(`| ${zone.name} | ${zone.seconds}s | ${zone.runs} | ${zone.states} | ${zone.pages.size} | ${zone.asked} | ${ran ? zone.violated ?? 0 : `did not run (exit ${zone.exit})`} |`);
  }

  line();
  line(`## Rules violated: ${violations.length}`);
  line();
  if (violations.length === 0) line('None.');
  const byRule = new Map();
  for (const violation of violations) byRule.set(violation.rule, [...(byRule.get(violation.rule) ?? []), violation]);
  for (const [rule, found] of byRule) {
    line(`### ${rule} (${found.length} run${found.length === 1 ? '' : 's'})`);
    line();
    for (const violation of found.slice(0, 3)) {
      line(`- zone \`${violation.zone}\`, state ${violation.state} of \`${violation.trace}\`, on \`${violation.url}\``);
      line(`  - after: \`${violation.action}\``);
      for (const value of violation.values) line(`  - ${value}`);
      line(`  - look at it: \`npm run fuzz:inspect -- ${inFolder(violation.trace)}\``);
    }
    if (found.length > 3) line(`- … and ${found.length - 3} more: ${found.slice(3).map((violation) => `\`${violation.trace}\``).join(', ')}`);
    line();
  }

  line('## What the server said');
  line();
  if (serverErrors.length === 0) line('No request was answered with a 5xx.');
  else {
    line('Answered with a 5xx. A stream the browser left before it ended (the assistant, live updates) is logged as a 500 although the browser was answered 200: `noRequestFailsOnTheServer` is the rule that reads what the browser got.');
    line();
    const counted = new Map();
    for (const error of serverErrors) {
      const key = `${error.status} ${error.where} (zone ${error.zone})`;
      counted.set(key, (counted.get(key) ?? 0) + 1);
    }
    for (const [key, count] of counted) line(`- ${count} × ${key}`);
  }
  line();
  if (readersTripChanged.length === 0) {
    line('The trip the viewer and share zones read is as it was before the campaign: nobody who may only read changed it.');
  } else {
    line(`**The trip the viewer and share zones read was changed** (${readersTripChanged.join(', ')} of its API). Nobody else runs on that trip. Before and after are in \`${inFolder('readers-trip.json')}\`.`);
  }

  const expected = routes.filter((route) => !notExpected.has(`${route.method} ${route.pattern}`));
  const reached = expected.filter((route) => [...route.asked.keys()].some((status) => status < '400'));
  const refusedOnly = expected.filter((route) => route.asked.size > 0 && !reached.includes(route));
  const missed = expected.filter((route) => route.asked.size === 0);
  const name = (route) => `${route.method} ${route.pattern}${route.params ? `?${route.params}` : ''}`;

  line();
  line(`## Routes: ${reached.length} of ${expected.length} asked for and answered`);
  line();
  line('The routes of the web controllers, by the requests the server answered during the zones.');
  line();
  if (missed.length > 0) {
    line(`### Never asked for (${missed.length})`);
    line();
    for (const route of missed) line(`- \`${name(route)}\``);
    line();
  }
  if (refusedOnly.length > 0) {
    line(`### Only ever refused (${refusedOnly.length})`);
    line();
    for (const route of refusedOnly) line(`- \`${name(route)}\`: ${[...route.asked].map(([status, count]) => `${count} × ${status}`).join(', ')}`);
    line();
  }
  line(`### Not expected (${routes.length - expected.length})`);
  line();
  for (const route of routes.filter((candidate) => notExpected.has(`${candidate.method} ${candidate.pattern}`))) {
    const asked = route.asked.size > 0 ? ' (asked for all the same)' : '';
    line(`- \`${name(route)}\`: ${notExpected.get(`${route.method} ${route.pattern}`)}${asked}`);
  }
  line();
  line(`<details><summary>Asked for and answered (${reached.length})</summary>`);
  line();
  for (const route of reached) {
    line(`- \`${name(route)}\`: ${[...route.asked].map(([status, count]) => `${count} × ${status}`).join(', ')} (${[...route.zones].join(', ')})`);
  }
  line();
  line('</details>');

  const inTemplates = templateIds();
  const known = [...inTemplates];
  const onScreen = known.filter((id) => offered.has(id));
  const untouched = [...offered].filter((id) => !acted.has(id)).sort();
  line();
  line(`## Controls: ${acted.size} acted on, ${offered.size} on screen`);
  line();
  line(`By \`data-testid\`. The templates have ${known.length} ids written out; ${onScreen.length} of them were a control on screen in some state (the others are not controls, belong to pages no zone opens, or were never shown).`);
  line();
  line(`### On screen and never acted on (${untouched.length})`);
  line();
  line(untouched.length === 0 ? 'None.' : untouched.map((id) => `\`${id}\``).join(' '));

  line();
  writeFileSync(join(run, 'report.md'), out.join('\n'));
  process.stdout.write(`\n${out.join('\n')}\n`);
  process.stdout.write(`Report: ${join(run, 'report.md')}\n`);
  process.exitCode = violations.length > 0 || readersTripChanged.length > 0 ? 2 : 0;
}

main().catch((error) => {
  process.stderr.write(`${error.message}\n`);
  process.exitCode = 1;
});
