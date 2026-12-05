import test from 'node:test';
import assert from 'node:assert/strict';
import { getBillingProfile } from '../src/data/pricing';
import { INITIAL_SERVICES } from '../src/data/mockData';

const service = (id: string, title: string) => ({ id, title, category: 'electrician' as const });

test('fan repair, fan installation and MCB installation are priced per unit', () => {
  assert.equal(getBillingProfile(service('elec-fan', 'Ceiling Fan Repair & Installation')).unit, 'per_piece');
  assert.equal(getBillingProfile(service('elec-fan-install', 'Ceiling Fan Installation')).unit, 'per_piece');
  assert.equal(getBillingProfile(service('elec-mcb-install', 'MCB Installation')).unit, 'per_piece');
});

test('light installation is priced per light point', () => {
  assert.equal(getBillingProfile(service('elec-light-install', 'Light Fitting Installation')).unit, 'per_point');
});

test('all car washing tasks use a numeric per-vehicle rate', () => {
  assert.equal(getBillingProfile({ id: 'car-wash-full-service', title: 'Complete car wash', category: 'car_wash' }).unit, 'per_job');
  assert.equal(getBillingProfile({ id: 'car-wash-detailing', title: 'Car polishing and detailing', category: 'car_wash' }).unit, 'per_job');
});

test('all transport services use a numeric per-trip rate', () => {
  assert.equal(getBillingProfile({ id: 'transport-shop-delivery', title: 'Shop purchase pickup and home delivery', category: 'transport' }).unit, 'per_trip');
  assert.equal(getBillingProfile({ id: 'transport-mini-truck', title: 'Mini truck and house shifting transport', category: 'transport' }).unit, 'per_trip');
});

test('every active service item has a numeric billing unit, never quote-only', () => {
  assert.ok(INITIAL_SERVICES.length > 0);
  for (const item of INITIAL_SERVICES) {
    assert.notEqual(getBillingProfile(item).unit, 'quote', `${item.category}/${item.id} must have a numeric unit`);
  }
});
