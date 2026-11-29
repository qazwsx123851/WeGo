import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';

import { NAV_ORDER, navDirection, navScope } from '../src/js/lib/page-transition.js';

const at = (kind, item, pathname) => ({ kind, item, scope: navScope(kind, pathname) });

test('navScope: the trip bar belongs to one trip, the global bar to the site', () => {
  assert.equal(navScope('trip', '/trips/12/expenses/7'), '/trips/12');
  assert.equal(navScope('trip', '/trips/12'), '/trips/12');
  assert.equal(navScope('trip', '/demo/trip/activities'), '/demo/trip');
  assert.equal(navScope('global', '/profile/edit'), '/');
  assert.equal(navScope('none', '/login'), null);
  assert.equal(navScope(undefined, '/'), null);
  assert.equal(navScope('trip', '/trips'), null);
});

test('navDirection: a later item is forward, an earlier one is back', () => {
  const overview = at('trip', 'overview', '/trips/12');
  const expenses = at('trip', 'expenses', '/trips/12/expenses');
  const todos = at('trip', 'todos', '/trips/12/todos');
  assert.equal(navDirection(overview, expenses), 'nav-forward');
  assert.equal(navDirection(todos, expenses), 'nav-back');
  assert.equal(navDirection(at('global', 'trips', '/trips'), at('global', 'profile', '/profile')), 'nav-forward');
  assert.equal(navDirection(at('global', 'profile', '/profile'), at('global', 'expenses', '/expenses')), 'nav-back');
});

test('navDirection: a page inside an item counts as that item', () => {
  const detail = at('trip', 'expenses', '/trips/12/expenses/7');
  assert.equal(navDirection(detail, at('trip', 'todos', '/trips/12/todos')), 'nav-forward');
  // …and moving inside one item has no direction
  assert.equal(navDirection(at('trip', 'expenses', '/trips/12/expenses'), detail), null);
});

test('navDirection: no direction between bars, between trips, or without a bar', () => {
  const list = at('global', 'trips', '/trips');
  const trip = at('trip', 'overview', '/trips/12');
  assert.equal(navDirection(list, trip), null);
  assert.equal(navDirection(trip, list), null);
  assert.equal(navDirection(trip, at('trip', 'expenses', '/trips/99/expenses')), null);
  assert.equal(navDirection(at('none', undefined, '/login'), at('none', undefined, '/')), null);
  assert.equal(navDirection(null, trip), null);
  assert.equal(navDirection(trip, null), null);
  assert.equal(navDirection(trip, at('trip', 'somewhere', '/trips/12/x')), null);
});

test('NAV_ORDER is the order the navigation fragment shows', () => {
  const template = readFileSync(new URL('../../resources/templates/fragments/nav.html', import.meta.url), 'utf8');
  const keys = [...template.matchAll(/\{'([a-z]+)', '[^']+', '[a-z-]+', /g)].map((match) => match[1]);
  assert.deepEqual(keys, [...NAV_ORDER.trip, ...NAV_ORDER.global]);
});
