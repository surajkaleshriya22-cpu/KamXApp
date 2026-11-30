export type KamXAppAccountKind = 'CUSTOMER' | 'PARTNER';

/** Accept legacy stored IDs for lookups, but always show the KamXApp prefix in the app. */
export const normalizeQuickFixId = (value: unknown, kind: KamXAppAccountKind): string | null => {
  if (typeof value !== 'string') return null;
  const normalized = value.trim().toUpperCase();
  const prefixes = kind === 'CUSTOMER' ? ['KXC', 'QFC'] : ['KXP', 'QFP'];
  return prefixes.some(prefix => new RegExp('^' + prefix + '-\\d{8}$').test(normalized)) ? normalized : null;
};

export const toKamXAppDisplayId = (value: unknown): string => {
  if (typeof value !== 'string') return '';
  const normalized = value.trim().toUpperCase();
  if (/^QFC-\d{8}$/.test(normalized)) return normalized.replace(/^QFC/, 'KXC');
  if (/^QFP-\d{8}$/.test(normalized)) return normalized.replace(/^QFP/, 'KXP');
  return normalized;
};
).test(normalized)) ? normalized : null;
};

export const toKamXAppDisplayId = (value: unknown): string => {
  if (typeof value !== 'string') return '';
  const normalized = value.trim().toUpperCase();
  if (/^QFC-\d{8}$/.test(normalized)) return normalized.replace(/^QFC/, 'KXC');
  if (/^QFP-\d{8}$/.test(normalized)) return normalized.replace(/^QFP/, 'KXP');
  return normalized;
};
