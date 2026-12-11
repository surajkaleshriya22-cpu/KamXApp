import test from 'node:test';
import assert from 'node:assert/strict';
import { calculateRateQuote, createBookingPriceSnapshot, resolveLocationRateCard, type LocationRateCard } from '../src/data/rateCards';

const baseCard: LocationRateCard = {
  id: 'mp-indore-electrician-hour',
  state: 'Madhya Pradesh',
  district: 'Indore',
  city: 'Indore',
  serviceCategory: 'electrician',
  serviceId: 'elec-fan',
  unit: 'per_hour',
  currency: 'INR',
  rate: 200,
  minimumRate: 200,
  maximumRate: 200,
  minimumCharge: 250,
  materialsIncluded: false,
  approvalStatus: 'approved',
  effectiveFrom: '2026-11-01',
  sourceName: 'Admin verified local survey',
  sourceCheckedAt: '2026-11-01',
  notes: 'Test fixture only; not a published QuickFix rate.'
};

test('rate lookup selects the most specific approved locality card', () => {
  const tehsilCard = { ...baseCard, id: 'rau-specific', tehsil: 'Rau', rate: 220, minimumRate: 220, maximumRate: 220 };
  const result = resolveLocationRateCard(
    [baseCard, tehsilCard],
    { state: 'Madhya Pradesh', district: 'Indore', city: 'Indore', tehsil: 'Rau' },
    'electrician', 'elec-fan', 'per_hour', '2026-11-18'
  );
  assert.equal(result?.id, 'rau-specific');
});

test('district-wide Indore rate card applies to neighbourhoods such as Sukhliya', () => {
  const districtCard = { ...baseCard, city: undefined };
  const result = resolveLocationRateCard(
    [districtCard],
    { state: 'Madhya Pradesh', district: 'Indore', city: 'Sukhliya', tehsil: 'Indore' },
    'electrician', 'elec-fan', 'per_hour', '2026-11-18'
  );
  assert.equal(result?.id, districtCard.id);
});

test('rate lookup treats an MP division suffix as the same district label', () => {
  const result = resolveLocationRateCard(
    [baseCard],
    { state: 'Madhya Pradesh', district: 'Indore Division', city: 'Indore' },
    'electrician', 'elec-fan', 'per_hour', '2026-11-18'
  );
  assert.equal(result?.id, baseCard.id);
});

test('rate lookup never uses draft, expired or wrong location cards', () => {
  const result = resolveLocationRateCard(
    [{ ...baseCard, approvalStatus: 'draft' }, { ...baseCard, id: 'expired', effectiveTo: '2026-10-31' }],
    { state: 'Madhya Pradesh', district: 'Indore', city: 'Indore' },
    'electrician', 'elec-fan', 'per_hour', '2026-11-18'
  );
  assert.equal(result, null);
});

test('quote calculation applies minimum charge and base fee', () => {
  const quote = calculateRateQuote({
    unit: 'per_km', rate: 10, minimumRate: 10, maximumRate: 10, minimumCharge: 50,
    baseFee: 20, materialsIncluded: false
  }, 2);
  assert.equal(quote.totalMinimum, 50);
  assert.equal(quote.totalMaximum, 50);
  assert.equal(quote.baseFee, 20);
});

test('quote calculation rejects invalid quantities and inverted rate ranges', () => {
  assert.throws(() => calculateRateQuote({
    unit: 'per_day', minimumRate: 100, maximumRate: 90, minimumCharge: 0, materialsIncluded: false
  }, 1), /one fixed rate/);
  assert.throws(() => calculateRateQuote({
    unit: 'per_day', rate: 100, minimumRate: 100, maximumRate: 100, minimumCharge: 0, materialsIncluded: false
  }, 0), /positive number/);
});


test('percentage adjustment changes per-km and per-square-foot rates', () => {
  const km = calculateRateQuote({ unit: 'per_km', minimumRate: 100, maximumRate: 100, minimumCharge: 100, materialsIncluded: false, percentageAdjustment: 10 }, 1);
  assert.equal(km.rateMinimum, 110);
  assert.equal(km.totalMinimum, 110);
  assert.equal(km.appliedAdjustmentPercent, 10);
  const sqft = calculateRateQuote({ unit: 'per_sqft', minimumRate: 100, maximumRate: 100, minimumCharge: 100, materialsIncluded: false, percentageAdjustment: -10 }, 1);
  assert.equal(sqft.rate, 90);
  assert.equal(sqft.rateMinimum, 90);
  assert.equal(sqft.totalMinimum, 90);
});

test('percentage adjustment rejects values outside the safe range', () => {
  assert.throws(() => calculateRateQuote({ unit: 'per_point', minimumRate: 100, maximumRate: 100, minimumCharge: 100, materialsIncluded: false, percentageAdjustment: -101 }, 1), /between -100% and \+500%/);
});


test('item-specific rate never falls back to a category-wide or different work-item card', () => {
  const categoryWide = { ...baseCard, id: 'category-wide', serviceId: undefined };
  const anotherItem = { ...baseCard, id: 'light-rate', serviceId: 'elec-light', minimumRate: 90, maximumRate: 90 };
  const result = resolveLocationRateCard(
    [categoryWide, anotherItem],
    { state: 'Madhya Pradesh', district: 'Indore', city: 'Indore' },
    'electrician', 'elec-fan', 'per_hour', '2026-11-18'
  );
  assert.equal(result, null);
});

test('item-specific lookup rejects a rate from another partner category', () => {
  const plumberRate = { ...baseCard, id: 'plumber-fan', serviceCategory: 'plumber' };
  const result = resolveLocationRateCard(
    [plumberRate],
    { state: 'Madhya Pradesh', district: 'Indore', city: 'Indore' },
    'electrician', 'elec-fan', 'per_hour', '2026-11-18'
  );
  assert.equal(result, null);
});

test('quantity multiplies the exact work-item rate and separate items sum', () => {
  const fan = calculateRateQuote({
    unit: 'per_job', minimumRate: 200, maximumRate: 200, minimumCharge: 0, materialsIncluded: false
  }, 2);
  const light = calculateRateQuote({
    unit: 'per_job', minimumRate: 200, maximumRate: 200, minimumCharge: 0, materialsIncluded: false
  }, 1);
  assert.equal(fan.totalMinimum, 400);
  assert.equal(light.totalMinimum, 200);
  assert.equal(fan.totalMinimum + light.totalMinimum, 600);
});


test('booking price snapshot is copied and stays unchanged when Admin rate data changes', () => {
  const calculatedLines = [
    { serviceId: 'elec-fan', quantity: 2, unitRateMinimum: 200, lineTotalMinimum: 400, lineTotalMaximum: 500 },
    { serviceId: 'elec-light', quantity: 1, unitRateMinimum: 100, lineTotalMinimum: 100, lineTotalMaximum: 150 }
  ];
  const snapshot = createBookingPriceSnapshot(calculatedLines);

  // Simulate a later Admin edit/recalculation against the source objects.
  calculatedLines[0].unitRateMinimum = 900;
  calculatedLines[0].lineTotalMinimum = 1800;
  calculatedLines[1].lineTotalMaximum = 900;

  assert.equal(snapshot.totalMinimum, 500);
  assert.equal(snapshot.totalMaximum, 650);
  assert.equal(snapshot.lineItems[0].unitRateMinimum, 200);
  assert.equal(snapshot.lineItems[0].lineTotalMinimum, 400);
  assert.equal(snapshot.lineItems[1].lineTotalMaximum, 150);
});

test('single fixed rate applies positive increases and negative decreases to the same amount', () => {
  const increased = calculateRateQuote({ unit: 'per_job', rate: 200, minimumRate: 200, maximumRate: 200, minimumCharge: 0, materialsIncluded: false, percentageAdjustment: 10 }, 2);
  assert.equal(increased.rate, 220);
  assert.equal(increased.rateMaximum, 220);
  assert.equal(increased.totalMinimum, 440);
  const decreased = calculateRateQuote({ unit: 'per_job', rate: 200, minimumRate: 200, maximumRate: 200, minimumCharge: 0, materialsIncluded: false, percentageAdjustment: -10 }, 1);
  assert.equal(decreased.rate, 180);
  assert.equal(decreased.totalMaximum, 180);
});

test('legacy cards with a true min/max range cannot be quoted until Admin sets one fixed rate', () => {
  const legacyRange = { ...baseCard, rate: undefined, minimumRate: 150, maximumRate: 200 };
  assert.equal(resolveLocationRateCard([legacyRange], { state: 'Madhya Pradesh', district: 'Indore', city: 'Indore' }, 'electrician', 'elec-fan', 'per_hour', '2026-11-18'), null);
  assert.throws(() => calculateRateQuote(legacyRange, 1), /one fixed rate/);
});


test('mixed work items resolve independently by their own service category and service ID', () => {
  const fanCard = { ...baseCard, id: 'fan-indore', serviceCategory: 'electrician', serviceId: 'elec-fan', unit: 'per_piece' as const, rate: 150, minimumRate: 150, maximumRate: 150, minimumCharge: 0 };
  const mcbCard = { ...baseCard, id: 'mcb-indore', serviceCategory: 'electrician', serviceId: 'elec-mcb', unit: 'per_piece' as const, rate: 250, minimumRate: 250, maximumRate: 250, minimumCharge: 0 };
  const switchCard = { ...baseCard, id: 'switch-indore', serviceCategory: 'electrician', serviceId: 'elec-switch', unit: 'per_piece' as const, rate: 50, minimumRate: 50, maximumRate: 50, minimumCharge: 0 };
  const location = { state: 'Madhya Pradesh', district: 'Indore', city: 'Indore' };
  const fan = resolveLocationRateCard([fanCard, mcbCard, switchCard], location, 'electrician', 'elec-fan', 'per_piece', '2026-11-18');
  const mcb = resolveLocationRateCard([fanCard, mcbCard, switchCard], location, 'electrician', 'elec-mcb', 'per_piece', '2026-11-18');
  const sw = resolveLocationRateCard([fanCard, mcbCard, switchCard], location, 'electrician', 'elec-switch', 'per_piece', '2026-11-18');
  assert.equal(fan?.id, 'fan-indore');
  assert.equal(mcb?.id, 'mcb-indore');
  assert.equal(sw?.id, 'switch-indore');
  const total = calculateRateQuote(fan!, 1).totalMinimum +
    calculateRateQuote(mcb!, 1).totalMinimum +
    calculateRateQuote(sw!, 1).totalMinimum;
  assert.equal(total, 450);
});

test('mixed work quantities multiply each selected service rate independently', () => {
  const fan = calculateRateQuote({ unit: 'per_piece', rate: 150, minimumRate: 150, maximumRate: 150, minimumCharge: 0, materialsIncluded: false }, 2);
  const mcb = calculateRateQuote({ unit: 'per_piece', rate: 250, minimumRate: 250, maximumRate: 250, minimumCharge: 0, materialsIncluded: false }, 1);
  const sw = calculateRateQuote({ unit: 'per_piece', rate: 50, minimumRate: 50, maximumRate: 50, minimumCharge: 0, materialsIncluded: false }, 3);
  assert.equal(fan.totalMinimum + mcb.totalMinimum + sw.totalMinimum, 700);
});
