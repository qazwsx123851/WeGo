#!/usr/bin/env node
/**
 * Runs a Bombadil campaign against a server of its own and says what it found and what it
 * reached.
 *
 *   npm run fuzz                      about ten minutes over all zones
 *   npm run fuzz -- --minutes 30      longer
 *   npm run fuzz -- --zone owner      one zone (or several: --zone owner,viewer)
 *   npm run fuzz:check                half a minute a zone: do the specifications still load
 *   npm run fuzz -- --keep-traces     keep the traces of runs that found nothing, too
 *
 * What it does, in order:
 *
 * 1. Starts the application with the `e2e` profile (an in-memory database) on a port of
 *    its own, so it runs beside a development server or the Playwright suite. The server
 *    writes every request it answers to a file: that is what the report counts routes by.
 * 2. Makes the people and the trips the zones start from (seed.setup.ts).
 * 3. Type-checks the specifications.
 * 4. Runs the zones one after the other. A zone is a part of the product seen by one
 *    kind of person; they share one database, so they do not run at the same time.
 * 5. Writes the report (coverage.mjs) and stops the server.
 *
 * Exits with 0 when nothing was violated, 2 when something was, 1 when it could not run.
 *
 * Never point this at a server that holds anything of value: Bombadil sends forms and
 * deletes what it finds.
 */
import { spawn, spawnSync } from 'node:child_process';
import { createWriteStream, existsSync, mkdirSync, readFileSync, statSync, writeFileSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const HERE = dirname(fileURLToPath(import.meta.url));
const E2E = resolve(HERE, '..');
const ROOT = resolve(E2E, '..');
const OUT = join(HERE, 'out');

// Bombadil is a package of this folder (package.json here), not of the E2E suite
const BOMBADIL = join(HERE, 'node_modules', '.bin', 'bombadil');

const PORT = Number(process.env.BOMBADIL_PORT ?? 8089);
const ORIGIN = `http://localhost:${PORT}`;

/**
 * The zones. `share` is the part of the campaign's time a zone gets; `start` is where
 * every run of the zone begins; `session` names whose session cookie the browser is given
 * (seed.setup.ts), and a zone without one is somebody not signed in. `intro` leaves the
 * card on the trip list that says what the product is for, which the other zones are given
 * closed, as the suite is: only this zone has the trip list.
 */
const ZONES = [
  { name: 'owner', share: 6, session: 'owner', start: (seed) => `/trips/${seed.trips.tokyo}` },
  { name: 'global', share: 4, session: 'global', intro: true, start: () => '/trips' },
  { name: 'viewer', share: 2, session: 'viewer', start: (seed) => `/trips/${seed.trips.kyoto}` },
  { name: 'share', share: 2, start: (seed) => seed.share },
  { name: 'demo', share: 3, start: () => '/demo/trip' },
  { name: 'public', share: 1, start: () => '/' },
];

function options(argv) {
  const opts = { minutes: 10, runSeconds: 45, zones: null, keepTraces: false, check: false };
  for (let i = 0; i < argv.length; i++) {
    const arg = argv[i];
    if (arg === '--minutes') opts.minutes = Number(argv[++i]);
    else if (arg === '--run-seconds') opts.runSeconds = Number(argv[++i]);
    else if (arg === '--zone') opts.zones = argv[++i].split(',');
    else if (arg === '--keep-traces') opts.keepTraces = true;
    else if (arg === '--check') opts.check = true;
    else throw new Error(`Unknown option ${arg}`);
  }
  if (!(opts.minutes > 0) || !(opts.runSeconds > 0)) throw new Error('--minutes and --run-seconds take a number above zero');
  const unknown = (opts.zones ?? []).filter((name) => !ZONES.some((zone) => zone.name === name));
  if (unknown.length > 0) throw new Error(`No such zone: ${unknown.join(', ')} (there are ${ZONES.map((zone) => zone.name).join(', ')})`);
  return opts;
}

const say = (text) => process.stdout.write(`${text}\n`);

async function answers(url) {
  try {
    return (await fetch(url)).ok;
  } catch {
    return false;
  }
}

/** Starts the application and waits until it answers. Returns the function that stops it. */
async function startServer(run) {
  if (await answers(`${ORIGIN}/api/health`)) {
    throw new Error(`Something already answers on port ${PORT}. Stop it, or choose another port with BOMBADIL_PORT.`);
  }
  // The command the Playwright suite starts its server with (playwright.config.ts), with
  // one difference: the CSS and JS are never built here. What is served is the build
  // output in the repository, which `npm run build` in src/main/frontend writes and CI
  // checks is current. The port and the request log are given through the environment,
  // which Spring reads.
  const command = ['./mvnw', 'spring-boot:run', '-DskipTests', '-Dskip.frontend=true', '-Dspring-boot.run.profiles=e2e', '-Dspring-boot.run.useTestClasspath=true'];
  const log = createWriteStream(join(run, 'server.log'));
  const server = spawn(command[0], command.slice(1), {
    cwd: ROOT,
    detached: true, // a group of its own: Maven starts the application as a child
    stdio: ['ignore', 'pipe', 'pipe'],
    env: {
      ...process.env,
      SERVER_PORT: String(PORT),
      SERVER_TOMCAT_ACCESSLOG_ENABLED: 'true',
      SERVER_TOMCAT_ACCESSLOG_DIRECTORY: run,
      SERVER_TOMCAT_ACCESSLOG_PREFIX: 'access',
      SERVER_TOMCAT_ACCESSLOG_SUFFIX: '.log',
      SERVER_TOMCAT_ACCESSLOG_FILE_DATE_FORMAT: '',
      SERVER_TOMCAT_ACCESSLOG_ROTATE: 'false',
      SERVER_TOMCAT_ACCESSLOG_BUFFERED: 'false',
      // method, status, path, query (with its "?"; "-" when there is none)
      SERVER_TOMCAT_ACCESSLOG_PATTERN: '%m %s %U %q',
    },
  });
  server.stdout.pipe(log);
  server.stderr.pipe(log);
  let exited = null;
  server.on('exit', (code) => { exited = code; });

  const stop = () => {
    if (exited !== null) return;
    try {
      process.kill(-server.pid, 'SIGTERM');
    } catch {
      // already gone
    }
  };

  const limit = Date.now() + (process.env.CI ? 300_000 : 180_000);
  while (!(await answers(`${ORIGIN}/api/health`))) {
    if (exited !== null) throw new Error(`The server stopped while starting (exit ${exited}). See ${join(run, 'server.log')}`);
    if (Date.now() > limit) {
      stop();
      throw new Error(`The server did not answer in time. See ${join(run, 'server.log')}`);
    }
    await new Promise((done) => setTimeout(done, 1000));
  }
  return stop;
}

function npx(args, env = {}) {
  return spawnSync('npx', args, { cwd: E2E, stdio: 'inherit', env: { ...process.env, ...env } });
}

/** Makes what the zones start from, and returns it */
function seed() {
  const files = join(OUT, 'files');
  mkdirSync(files, { recursive: true });
  const picture = join(files, 'ticket.png');
  const text = join(files, 'notes.txt');
  writeFileSync(
    picture,
    Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==', 'base64')
  );
  writeFileSync(text, 'not a document\n');

  const made = npx(['playwright', 'test', '--config=bombadil/playwright.config.ts'], { BASE_URL: ORIGIN, BOMBADIL_OUT: OUT });
  if (made.status !== 0) throw new Error('Could not make the trips the zones start from (bombadil/seed.setup.ts)');

  const path = join(OUT, 'seed.json');
  const data = { ...JSON.parse(readFileSync(path, 'utf8')), files: { picture, text } };
  writeFileSync(path, JSON.stringify(data, null, 2));
  return data;
}

/**
 * 小芳's trip as she reads it through the API: its stops, expenses, todos, documents,
 * people and what is owed. The viewer and share zones run on this trip and may change
 * none of it, whatever a page let them send: the same reading before and after the
 * campaign is the check that does not depend on what the pages showed.
 */
async function readersTrip(data) {
  const trip = `/api/trips/${data.trips.kyoto}`;
  const read = {};
  for (const part of ['', '/activities', '/expenses', '/todos', '/documents', '/members', '/settlement']) {
    const response = await fetch(ORIGIN + trip + part, { headers: { cookie: `JSESSIONID=${data.sessions.host}` } });
    // Only what was asked for: the envelope around it carries the time of the answer
    read[part || '/'] = response.ok ? JSON.stringify((await response.json()).data) : `status ${response.status}`;
  }
  return read;
}

/** Runs one zone. Returns Bombadil's exit code. */
function fuzz(zone, data, run, seconds, runSeconds) {
  const args = [
    'browser', 'fuzz', '--headless',
    '--time-limit-fuzz', `${seconds}s`,
    '--time-limit-run', `${Math.min(runSeconds, seconds)}s`,
    '--output-path', join(run, `${zone.name}.bin`),
  ];
  // A runner of GitHub does not let Chrome build its sandbox
  if (process.env.CI) args.push('--no-sandbox');
  if (!zone.intro) args.push('--cookie', 'wego_intro=seen');
  if (zone.session) args.push('--cookie', `JSESSIONID=${data.sessions[zone.session]}`);
  args.push(ORIGIN + zone.start(data), join('bombadil', 'spec', `${zone.name}.ts`));

  return new Promise((done, failed) => {
    const child = spawn(BOMBADIL, args, { cwd: E2E, stdio: ['ignore', 'pipe', 'pipe'] });
    const log = createWriteStream(join(run, `${zone.name}.log`));
    let tail = '';
    const keep = (chunk) => {
      log.write(chunk);
      tail = (tail + chunk).slice(-4000);
    };
    child.stdout.on('data', keep);
    child.stderr.on('data', keep);
    child.on('error', failed);
    child.on('exit', (code) => {
      log.end();
      // 0: nothing violated; 2: something was. Anything else: it did not run.
      if (code !== 0 && code !== 2) {
        // Bombadil redraws a status line; what is left after the last redraw says why
        const last = tail.split('\u001b[2J').pop().replace(/\u001b\[[0-9;]*[A-Za-z]/g, '').trim();
        say(last.split('\n').slice(-15).join('\n'));
      }
      done(code);
    });
  });
}

async function main() {
  const opts = options(process.argv.slice(2));
  if (!existsSync(BOMBADIL)) throw new Error('Bombadil is not installed. In e2e: npm ci --prefix bombadil');
  const zones = ZONES.filter((zone) => !opts.zones || opts.zones.includes(zone.name));
  const stamp = new Date().toISOString().replace(/[:.]/g, '-').slice(0, 19);
  const run = join(OUT, stamp);
  mkdirSync(run, { recursive: true });

  say(`Starting the application on ${ORIGIN} …`);
  const stopServer = await startServer(run);
  let stopped = false;
  const stop = () => {
    if (!stopped) stopServer();
    stopped = true;
  };
  process.on('SIGINT', () => { stop(); process.exit(1); });
  process.on('SIGTERM', () => { stop(); process.exit(1); });

  try {
    const data = seed();

    const checked = npx(['tsc', '--noEmit', '-p', 'bombadil/spec']);
    if (checked.status !== 0) throw new Error('The specifications do not type-check');

    const before = await readersTrip(data);
    const accessLog = join(run, 'access.log');
    const size = () => (existsSync(accessLog) ? statSync(accessLog).size : 0);
    const shares = zones.reduce((sum, zone) => sum + zone.share, 0);
    const results = [];
    for (const zone of zones) {
      const seconds = opts.check ? 30 : Math.max(30, Math.round((opts.minutes * 60 * zone.share) / shares));
      say(`\nZone ${zone.name}: ${seconds}s from ${zone.start(data).replace(/[A-Za-z0-9_-]{30,}$/, '…')}`);
      const from = size();
      const code = await fuzz(zone, data, run, seconds, opts.runSeconds);
      results.push({ name: zone.name, seconds, exit: code, requests: [from, size()] });
      say(code === 0 ? '  nothing violated' : code === 2 ? '  VIOLATIONS' : `  did not run (exit ${code})`);
    }
    const after = await readersTrip(data);
    const changed = Object.keys(before).filter((part) => before[part] !== after[part]);
    if (changed.length > 0) writeFileSync(join(run, 'readers-trip.json'), JSON.stringify({ before, after }, null, 2));
    writeFileSync(join(run, 'zones.json'), JSON.stringify({ origin: ORIGIN, zones: results, readersTripChanged: changed }, null, 2));
    stop();

    const report = spawnSync(process.execPath, [join(HERE, 'coverage.mjs'), run, ...(opts.keepTraces ? ['--keep-traces'] : [])], { stdio: 'inherit' });
    if (report.status !== 0 && report.status !== 2) throw new Error('The report could not be written');
    if (results.some((result) => result.exit !== 0 && result.exit !== 2)) process.exitCode = 1;
    else process.exitCode = report.status;
  } finally {
    stop();
  }
}

main().catch((error) => {
  process.stderr.write(`\n${error.message}\n`);
  process.exitCode = 1;
});
