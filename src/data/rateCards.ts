import type { BillingUnit } from './pricing';

export type RateApprovalStatus = 'draft' | 'approved' | 'retired';
export type RateLocationLevel = 'tehsil' | 'city' | 'district' | 'state';

export interface LocationRateCard {
  id: string;
  state: string;
  district: string;
  city?: string;
  tehsil?: string;
  serviceCategory: string;
  serviceId?: string;
  unit: BillingUnit;
  currency: 'INR';
  /** One published fixed rate. Legacy range fields remain optional for old Firestore records. */
  rate?: number;
  minimumRate: number;
  maximumRate: number;
  minimumCharge: number;
  baseFee?: number;
  percentageAdjustment?: number;
  materialsIncluded: boolean;
  approvalStatus: RateApprovalStatus;
  effectiveFrom: string;
  effectiveTo?: string;
  sourceName: string;
  sourceUrl?: string;
  sourceCheckedAt: string;
  approvedBy?: string;
  approvedAt?: string;
  notes: string;
}

export interface RateLookupLocation {
  state: string;
  district: string;
  city?: string;
  tehsil?: string;
}

export interface RateQuote {
  unit: BillingUnit;
  quantity: number;
  rate: number;
  rateMinimum: number;
  rateMaximum: number;
  subtotalMinimum: number;
  subtotalMaximum: number;
  baseFee: number;
  minimumCharge: number;
  totalMinimum: number;
  totalMaximum: number;
  materialsIncluded: boolean;
  appliedAdjustmentPercent: number;
}

/**
 * Resolve only published/approved rates. More specific locality wins:
 * tehsil > city > district > state. No silent fallback to mockData startingPrice.
 */
export function resolveLocationRateCard(
  cards: LocationRateCard[],
  location: RateLookupLocation,
  serviceCategory: string,
  serviceId: string,
  unit: BillingUnit,
  onDate: string
): LocationRateCard | null {
  const norm = (value?: string) => (value || '').trim().toLocaleLowerCase('en-IN').replace(/\s+/g, ' ');
  // Some MP location pickers return "Indore Division" while rate cards use
  // the district label "Indore". Normalize the administrative suffix only;
  // do not broaden matching across different districts.
  const normDistrict = (value?: string) => norm(value).replace(/\s+division$/, '').trim();
  const candidates = cards.filter(card =>
    card.approvalStatus === 'approved' &&
    norm(card.state) === norm(location.state) &&
    normDistrict(card.district) === normDistrict(location.district) &&
    (!card.city || norm(card.city) === norm(location.city)) &&
    (!card.tehsil || norm(card.tehsil) === norm(location.tehsil)) &&
    norm(card.serviceCategory) === norm(serviceCategory) &&
    Boolean(serviceId) && card.serviceId === serviceId &&
    // A published customer rate must never produce a ₹0 service quote.
    Number.isFinite(card.rate ?? (card.minimumRate === card.maximumRate ? card.minimumRate : NaN)) &&
    (card.rate ?? card.minimumRate) > 0 &&
    norm(card.unit) === norm(unit) &&
    card.effectiveFrom <= onDate &&
    (!card.effectiveTo || card.effectiveTo >= onDate)
  );
  const specificity = (card: LocationRateCard) =>
    (card.tehsil ? 4 : 0) + (card.city ? 2 : 0) + (card.serviceId ? 1 : 0);
  candidates.sort((a, b) => specificity(b) - specificity(a) || b.effectiveFrom.localeCompare(a.effectiveFrom));
  return candidates[0] || null;
}

export function calculateRateQuote(
  card: Pick<LocationRateCard, 'unit' | 'minimumRate' | 'maximumRate' | 'minimumCharge' | 'baseFee' | 'materialsIncluded' | 'percentageAdjustment'> & { rate?: number },
  quantity: number
): RateQuote {
  if (!Number.isFinite(quantity) || quantity <= 0) {
    throw new Error('Quantity must be a positive number.');
  }
  const fixedRate = card.rate ?? (card.minimumRate === card.maximumRate ? card.minimumRate : NaN);
  if (!Number.isFinite(fixedRate) || fixedRate <= 0) throw new Error('Admin must set one fixed rate before this card can be quoted.');
  for (const amount of [fixedRate, card.minimumCharge, card.baseFee || 0]) {
    if (!Number.isFinite(amount) || amount < 0) throw new Error('Rate card contains an invalid amount.');
  }
  const adjustment = card.percentageAdjustment ?? 0;
  if (!Number.isFinite(adjustment) || adjustment < -100 || adjustment > 500) throw new Error('Percentage adjustment must be between -100% and +500%.');
  const factor = 1 + adjustment / 100;
  const adjusted = (amount: number) => Math.round(amount * factor * 100) / 100;
  const rate = adjusted(fixedRate);
  const rateMinimum = rate;
  const rateMaximum = rate;
  const minimumCharge = adjusted(card.minimumCharge);
  const baseFee = adjusted(card.baseFee || 0);
  const subtotalMinimum = quantity * rateMinimum + baseFee;
  const subtotalMaximum = quantity * rateMaximum + baseFee;
  return { unit: card.unit, quantity, rate, rateMinimum, rateMaximum, subtotalMinimum, subtotalMaximum, baseFee, minimumCharge, totalMinimum: Math.max(subtotalMinimum, minimumCharge), totalMaximum: Math.max(subtotalMaximum, minimumCharge), materialsIncluded: card.materialsIncluded, appliedAdjustmentPercent: adjustment };
}

/** MP statutory wage floor reference, not a customer-facing service tariff. */
export const MP_STATUTORY_DAILY_WAGE_FLOOR = {
  jurisdiction: 'Madhya Pradesh',
  effectiveFrom: '2026-10-01',
  effectiveTo: '2027-03-31',
  currency: 'INR',
  daily: {
    unskilled: 484,
    semiSkilled: 522,
    skilled: 588,
    highlySkilled: 651
  },
  sourceName: 'Madhya Pradesh Labour Commissioner notification 30 September 2026, Order 22284',
  sourceUrl: 'https://nkonehrsolutions.com/notifications/minimum-wages/madhya-pradesh-2026-10.pdf',
  notes: 'Applies only to covered scheduled employments. Confirm the applicable employment schedule and legal coverage. This is a statutory wage floor reference, not a retail customer service price.'
} as const;


/**
 * Copy the exact itemized amounts into a booking-owned snapshot.
 * Later edits to Admin rate cards must never alter an existing booking quote.
 */
export function createBookingPriceSnapshot<T extends {
  lineTotalMinimum: number;
  lineTotalMaximum: number;
}>(lineItems: readonly T[]) {
  const snapshotLines = lineItems.map(line => ({ ...line }));
  return {
    lineItems: snapshotLines,
    totalMinimum: snapshotLines.reduce((sum, line) => sum + line.lineTotalMinimum, 0),
    totalMaximum: snapshotLines.reduce((sum, line) => sum + line.lineTotalMaximum, 0)
  };
}
