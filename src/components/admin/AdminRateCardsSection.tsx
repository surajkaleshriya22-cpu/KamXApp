import React, { useCallback, useEffect, useState } from 'react';
import { auth, isFirebaseConfigured } from '../../lib/firebase';
import { getBillingProfile } from '../../data/pricing';
import { INITIAL_SERVICES } from '../../data/mockData';
import type { BillingUnit } from '../../data/pricing';
import type { LocationRateCard, RateApprovalStatus } from '../../data/rateCards';

const units: BillingUnit[] = ['per_visit', 'per_point', 'per_piece', 'per_hour', 'per_day', 'per_sqft', 'per_kg', 'per_km', 'per_trip', 'per_job'];
const categories = Array.from(new Set(INITIAL_SERVICES.map(item => item.category))).sort();

const blank = {
  state: 'Madhya Pradesh', district: 'Indore', city: '', tehsil: '',
  serviceCategory: 'electrician', serviceId: '', unit: 'per_visit' as BillingUnit,
  rate: '', minimumCharge: '', baseFee: '0',
  materialsIncluded: false, effectiveFrom: new Date().toISOString().slice(0, 10),
  effectiveTo: '', sourceName: '', sourceUrl: '', notes: ''
};

const inputClass = 'w-full rounded-lg border border-slate-700 bg-slate-900 px-3 py-2 text-sm text-white placeholder:text-slate-500 focus:border-blue-500 focus:outline-none';
const labelClass = 'mb-1 block text-xs font-semibold text-slate-300';

export const AdminRateCardsSection: React.FC = () => {
  const [form, setForm] = useState(blank);
  const [editingCardId, setEditingCardId] = useState<string | null>(null);
  const [cards, setCards] = useState<LocationRateCard[]>([]);
  const [adjustmentInputs, setAdjustmentInputs] = useState<Record<string, string>>({});
  const [loading, setLoading] = useState(false);
  const [savingCardId, setSavingCardId] = useState<string | null>(null);
  const [authorized, setAuthorized] = useState(false);
  const [message, setMessage] = useState('');
  const [error, setError] = useState('');

  const adminRequest = async (path: string, method = 'GET', body?: Record<string, unknown>) => {
    const user = auth.currentUser;
    if (!user) throw new Error('Admin Firebase session missing. Please sign in again.');
    const token = await user.getIdToken(true);
    const response = await fetch(path, {
      method,
      headers: { Authorization: 'Bearer ' + token, 'Content-Type': 'application/json', Accept: 'application/json' },
      ...(body ? { body: JSON.stringify(body) } : {})
    });
    const result = await response.json().catch(() => ({}));
    if (!response.ok || !result.success) throw new Error(result.error || 'Secure Admin request failed.');
    return result;
  };

  const loadCards = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const result = await adminRequest('/api/admin/rate-cards');
      setAuthorized(true);
      setCards((Array.isArray(result.cards) ? result.cards : [])
        .map((item: LocationRateCard) => item)
        .sort((a: LocationRateCard, b: LocationRateCard) => b.effectiveFrom.localeCompare(a.effectiveFrom)));
    } catch (e) {
      setAuthorized(false);
      setError(e instanceof Error ? e.message : 'Rate cards could not be loaded.');
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => { if (isFirebaseConfigured) void loadCards(); }, [loadCards]);


  const normalizeIndoreRateScope = async () => {
    setMessage('');
    setError('');
    try {
      const result = await adminRequest('/api/admin/rate-cards', 'POST', { action: 'normalize_indore_scope' });
      setMessage('Indore locality fix applied to ' + result.updated + ' existing approved rates. All rate amounts were preserved.');
      await loadCards();
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Indore locality fix could not be applied.');
    }
  };

  const prepareMcbIndoreDraft = async () => {
    setMessage('');
    setError('');
    try {
      const result = await adminRequest('/api/admin/rate-cards', 'POST', { action: 'prepare_mcb_indore_draft' });
      if (result.status === 'created') setMessage('MCB Indore draft created at ₹' + result.rate + ' / visit. This is only the old catalogue reference, NOT an approved customer rate. Admin must verify/edit the amount and approve it.');
      else if (result.status === 'retired') setMessage('MCB Indore rate card is retired. Review the saved card before creating or approving a replacement.');
      else setMessage('MCB Indore rate card already exists (' + result.approvalStatus + '). It was not overwritten. Find “MCB Tripping & Short Circuit Fix” in Saved rate cards, edit the actual rate if needed, then approve only after verification.');
      await loadCards();
    } catch (e) {
      setError(e instanceof Error ? e.message : 'MCB Indore draft could not be prepared.');
    }
  };

  // Create item-specific draft cards only where an existing catalogue price exists.
  // No category fallback is invented and no draft is published automatically.
  const seedCompleteNumericCatalogue = async () => {
    setMessage('');
    setError('');
    try {
      const result = await adminRequest('/api/admin/rate-cards', 'POST', { action: 'seed_indore' });
      setMessage(result.created + ' item-wise draft rates created; ' + result.alreadyExists + ' existing cards left unchanged; ' + result.missingPrice + ' items need an Admin-entered rate; ' + result.retired + ' retired items skipped. No rates were auto-approved.');
      await loadCards();
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Complete numeric catalogue could not be saved.');
    }
  };

  const saveDraft = async (event: React.FormEvent) => {
    event.preventDefault();
    setMessage('');
    setError('');
    try {
      const rate = Number(form.rate);
      const charge = Number(form.minimumCharge), base = Number(form.baseFee || 0);
      if (!form.state.trim() || !form.district.trim() || !form.serviceCategory || !form.serviceId.trim() || !form.sourceName.trim()) throw new Error('State, district, partner category, specific work item and rate source are required.');
      if (![rate, charge, base].every(n => Number.isFinite(n) && n >= 0) || rate <= 0) throw new Error('Enter one valid fixed rate greater than zero.');
      if (!/^\d{4}-\d{2}-\d{2}$/.test(form.effectiveFrom) || (form.effectiveTo && form.effectiveTo < form.effectiveFrom)) throw new Error('Check the effective dates.');
      const payload = {
        state: form.state.trim(), district: form.district.trim(), city: form.city.trim(),
        tehsil: form.tehsil.trim(), serviceCategory: form.serviceCategory, serviceId: form.serviceId,
        unit: form.unit, rate, minimumRate: rate, maximumRate: rate, minimumCharge: charge, baseFee: base,
        effectiveFrom: form.effectiveFrom, effectiveTo: form.effectiveTo,
        sourceName: form.sourceName.trim(), sourceUrl: form.sourceUrl.trim(), notes: form.notes.trim()
      };
      if (editingCardId) {
        await adminRequest('/api/admin/rate-cards/' + encodeURIComponent(editingCardId), 'PATCH', { action: 'edit', ...payload });
        setMessage('Rate updated, approved and published immediately. Percentage adjustment is available on the saved rate card.');
        setEditingCardId(null);
      } else {
        const result = await adminRequest('/api/admin/rate-cards', 'POST', { action: 'create_draft', ...payload });
        if (result.approvalStatus !== 'approved' || result.published !== true) throw new Error('Rate was saved but the server did not confirm publication. Refresh and check the saved card.');
        setMessage('Rate approved and published immediately. Percentage adjustment is available below in Saved rate cards.');
      }
      setForm(blank);
      await loadCards();
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Rate could not be saved.');
    }
  };

  const startEditing = (card: LocationRateCard) => {
    setEditingCardId(card.id);
    setForm({
      state: card.state || '',
      district: card.district || '',
      city: card.city || '',
      tehsil: card.tehsil || '',
      serviceCategory: card.serviceCategory,
      serviceId: card.serviceId || '',
      unit: card.unit === 'quote' ? 'per_job' : card.unit,
      rate: String(card.rate ?? (card.minimumRate === card.maximumRate ? card.minimumRate : '')),
      minimumCharge: String(card.minimumCharge),
      baseFee: String(card.baseFee || 0),
      materialsIncluded: false,
      effectiveFrom: card.effectiveFrom,
      effectiveTo: card.effectiveTo || '',
      sourceName: card.sourceName || '',
      sourceUrl: card.sourceUrl || '',
      notes: card.notes || ''
    });
    setMessage(card.rate == null && card.minimumRate !== card.maximumRate ? 'This older card has a rate range. Enter the one approved fixed rate before saving.' : 'Editing selected rate card. Saving changes will publish one fixed rate for future bookings.');
    setError('');
  };

  const applyPercentageAdjustment = async (card: LocationRateCard) => {
    setMessage(''); setError('');
    setSavingCardId(card.id);
    try {
      const percent = Number(adjustmentInputs[card.id] ?? String(card.percentageAdjustment ?? 0));
      if (!Number.isFinite(percent) || percent < -100 || percent > 500) throw new Error('Percentage change must be between -100% (decrease) and +500% (increase).');
      const oldRate = card.rate ?? (card.minimumRate === card.maximumRate ? card.minimumRate : null);
      if (oldRate == null || !Number.isFinite(oldRate) || oldRate <= 0) throw new Error('Edit this card and enter one fixed rate before adjusting it.');
      const newRate = Math.round(oldRate * (1 + percent / 100) * 100) / 100;
      await adminRequest('/api/admin/rate-cards/' + encodeURIComponent(card.id), 'PATCH', { action: 'adjustment', percentageAdjustment: percent });
      await loadCards();
      setMessage('Saved successfully: ₹' + oldRate.toFixed(2) + ' → ₹' + newRate.toFixed(2) + ' (' + (percent > 0 ? '+' : '') + percent + '%). This applies to new quotes; existing bookings are unchanged.');
    } catch (e) { setError(e instanceof Error ? e.message : 'Percentage adjustment could not be saved.'); }
    finally { setSavingCardId(null); }
  };

  const changeStatus = async (card: LocationRateCard, status: RateApprovalStatus) => {
    setMessage(''); setError('');
    try {
      await adminRequest('/api/admin/rate-cards/' + encodeURIComponent(card.id), 'PATCH', { action: 'status', status });
      setMessage(status === 'approved' ? 'Rate card approved for future customer quotes.' : 'Rate card retired.');
      await loadCards();
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Rate-card status could not be changed.');
    }
  };

  if (!isFirebaseConfigured) return <div className="rounded-xl border border-amber-700 bg-amber-950/30 p-4 text-sm text-amber-200">Firebase environment is not configured. Rate-card management is disabled; no local/mock save is performed.</div>;

  return (
    <section className="space-y-4 text-slate-100">
      <div className="rounded-xl border border-blue-800 bg-slate-950 p-4">
        <h3 className="text-base font-bold">Location-wise Service Rate Cards</h3>
        <p className="mt-1 text-xs text-slate-400">Saving an Admin-entered fixed rate approves and publishes it immediately for new bookings. Percentage increase/decrease is available on each saved rate card. Specificity: Tehsil → City → District → State.</p>
        <p className="mt-2 text-xs">Admin claim: <span className={authorized ? 'text-emerald-400' : 'text-amber-300'}>{authorized ? 'verified' : 'not verified yet'}</span></p>
      </div>

      <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-blue-800 bg-blue-950/20 p-4">
        <div><h4 className="text-sm font-bold">Fix existing Indore locality rates</h4><p className="mt-1 text-xs text-slate-400">Apply existing approved Indore city rates across Indore district without changing any prices.</p></div>
        <button type="button" disabled={loading || !authorized} onClick={() => void normalizeIndoreRateScope()} className="rounded-lg bg-blue-700 px-3 py-2 text-xs font-bold text-white disabled:opacity-50">Fix Indore rate coverage</button>
      </div>
      <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-amber-700 bg-amber-950/30 p-4">
        <div><h4 className="text-sm font-bold">MCB Tripping &amp; Short Circuit Fix — Indore</h4><p className="mt-1 text-xs text-slate-300">Prepare or locate this exact work item's rate card. The ₹349 catalogue amount is only a draft reference; it is never auto-approved or shown as the customer's approved rate.</p></div>
        <button type="button" disabled={loading || !authorized} onClick={() => void prepareMcbIndoreDraft()} className="rounded-lg bg-amber-700 px-3 py-2 text-xs font-bold text-white disabled:opacity-50">Prepare / find MCB draft</button>
      </div>
      <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-amber-800 bg-amber-950/20 p-4">
        <div><h4 className="text-sm font-bold">Prepare item-wise rate drafts</h4><p className="mt-1 text-xs text-slate-400">Creates drafts only from existing catalogue prices. No guessed category rates are added, no existing cards are overwritten, and nothing is published until Admin reviews and approves each work item.</p></div>
        <button type="button" disabled={loading || !authorized} onClick={() => void seedCompleteNumericCatalogue()} className="rounded-lg bg-emerald-700 px-3 py-2 text-xs font-bold text-white disabled:opacity-50">Prepare item-wise draft rates</button>
      </div>

      <form onSubmit={saveDraft} className="grid grid-cols-1 gap-3 rounded-xl border border-slate-800 bg-slate-950 p-4 md:grid-cols-2">
        <h4 className="md:col-span-2 text-sm font-bold">Add or edit item-wise numeric rate</h4>
        {([
          ['state', 'State'], ['district', 'District'], ['city', 'City (optional)'], ['tehsil', 'Tehsil (optional)'],
          ['sourceName', 'Source / quotation reference'], ['sourceUrl', 'Source URL (optional)']
        ] as const).map(([key, title]) => <label key={key}><span className={labelClass}>{title}</span><input className={inputClass} value={form[key]} onChange={e => setForm(p => ({ ...p, [key]: e.target.value }))} /></label>)}
        <label><span className={labelClass}>Partner/service category</span><select className={inputClass} value={form.serviceCategory} onChange={e => setForm(p => ({ ...p, serviceCategory: e.target.value, serviceId: '' }))}>{categories.map(c => <option key={c} value={c}>{c.replaceAll('_', ' ')}</option>)}</select></label>
        <label><span className={labelClass}>Specific work item (required for customer booking)</span><select className={inputClass} value={form.serviceId} onChange={e => {
          const serviceId = e.target.value;
          const selected = INITIAL_SERVICES.find(item => item.id === serviceId);
          setForm(p => ({ ...p, serviceId, ...(selected ? { unit: getBillingProfile(selected).unit === 'quote' ? 'per_job' : getBillingProfile(selected).unit } : {}) }));
        }}><option value="">Select a work item</option>{INITIAL_SERVICES.filter(item => item.category === form.serviceCategory).map(item => <option key={item.id} value={item.id}>{item.title} · {item.hindiTitle || ''}</option>)}</select></label>
        <label><span className={labelClass}>Billing unit</span><select className={inputClass} value={form.unit} onChange={e => setForm(p => ({ ...p, unit: e.target.value as BillingUnit }))}>{units.map(u => <option key={u} value={u}>{u.replaceAll('_', ' ')}</option>)}</select></label>
        {([
          ['rate', 'One fixed service rate (₹)'], ['minimumCharge', 'Minimum customer charge (₹)'], ['baseFee', 'Base fee (₹)']
        ] as const).map(([key, title]) => <label key={key}><span className={labelClass}>{title}</span><input required type="number" min={key === 'rate' ? '0.01' : '0'} step="0.01" className={inputClass} value={form[key]} onChange={e => setForm(p => ({ ...p, [key]: e.target.value }))} /></label>)}
        <label><span className={labelClass}>Effective from</span><input required type="date" className={inputClass} value={form.effectiveFrom} onChange={e => setForm(p => ({ ...p, effectiveFrom: e.target.value }))} /></label>
        <label><span className={labelClass}>Effective to (optional)</span><input type="date" className={inputClass} value={form.effectiveTo} onChange={e => setForm(p => ({ ...p, effectiveTo: e.target.value }))} /></label>
        <div className="md:col-span-2 rounded-lg border border-amber-800 bg-amber-950/30 p-3 text-xs text-amber-200"><strong>Material policy:</strong> Materials are not included in the service rate. The customer must supply all required materials.</div>
        <label className="md:col-span-2"><span className={labelClass}>Notes / exclusions / evidence details</span><textarea className={inputClass} rows={2} value={form.notes} onChange={e => setForm(p => ({ ...p, notes: e.target.value }))} /></label>
        <div className="md:col-span-2 flex flex-wrap items-center gap-2"><button disabled={loading} className="rounded-lg bg-blue-600 px-4 py-2 text-sm font-bold disabled:opacity-50">{editingCardId ? 'Save changes & publish' : 'Save & publish rate'}</button>{editingCardId && <button type="button" onClick={() => { setEditingCardId(null); setForm(blank); }} className="rounded-lg border border-slate-700 px-4 py-2 text-sm">Cancel edit</button>}<button type="button" onClick={() => void loadCards()} className="rounded-lg border border-slate-700 px-4 py-2 text-sm">Refresh</button></div>
      </form>

      {message && <p role="status" className="rounded-lg border border-emerald-800 bg-emerald-950/30 p-3 text-xs text-emerald-300">{message}</p>}
      {error && <p role="alert" className="rounded-lg border border-rose-800 bg-rose-950/30 p-3 text-xs text-rose-300">{error}</p>}
      <div className="space-y-2">
        <div className="flex items-center justify-between"><h4 className="text-sm font-bold">Saved rate cards ({cards.length})</h4><span className="text-xs text-slate-400">{loading ? 'Loading…' : 'Firestore records'}</span></div>
        {cards.length === 0 && !loading && <p className="rounded-lg border border-slate-800 p-4 text-xs text-slate-400">No saved rate cards yet. Add a rate above and it will publish immediately after saving.</p>}
        {cards.map(card => <article key={card.id} className="space-y-2 rounded-xl border border-slate-800 bg-slate-950 p-3">
          <div className="flex flex-wrap items-start justify-between gap-2"><div><h5 className="text-sm font-bold">{INITIAL_SERVICES.find(item => item.id === card.serviceId)?.title || (card.serviceId || card.serviceCategory).replaceAll('_', ' ')} · {card.serviceCategory.replaceAll('_', ' ')} · {(card.rate ?? (card.minimumRate === card.maximumRate ? card.minimumRate : null)) != null ? '₹' + (card.rate ?? card.minimumRate) : 'Single rate required — legacy range'} / {card.unit.replaceAll('_', ' ')}</h5><p className="text-xs text-slate-400">{[card.tehsil, card.city, card.district, card.state].filter(Boolean).join(' · ')}</p></div><span className={card.approvalStatus === 'approved' ? 'inline-flex items-center gap-1 rounded-full bg-emerald-950 px-2 py-1 text-xs font-bold text-emerald-300' : 'rounded-full bg-amber-950 px-2 py-1 text-xs text-amber-300'}>{card.approvalStatus === 'approved' ? <><span aria-hidden="true">✓</span><span>प्रकाशित</span></> : card.approvalStatus === 'draft' ? 'ड्राफ्ट' : card.approvalStatus}</span></div>
          <p className="text-xs text-slate-400">Source: {card.sourceName} · Effective {card.effectiveFrom}{card.effectiveTo ? ' to ' + card.effectiveTo : ''}</p>
          <div className="flex flex-wrap items-end gap-2 rounded-lg border border-slate-800 p-2">
            <label className="min-w-36 flex-1"><span className={labelClass}>Admin rate change (%)</span><input aria-label={'Rate percentage change for ' + card.serviceCategory} type="number" min="-100" max="500" step="0.1" className={inputClass} value={adjustmentInputs[card.id] ?? String(card.percentageAdjustment ?? 0)} onChange={e => setAdjustmentInputs(p => ({ ...p, [card.id]: e.target.value }))} /></label>
            <button type="button" disabled={loading || !authorized || savingCardId === card.id} onClick={() => void applyPercentageAdjustment(card)} className="rounded-lg bg-blue-700 px-3 py-2 text-xs font-bold disabled:opacity-50">{savingCardId === card.id ? 'Saving…' : 'Save rate change'}</button>
            <p className="w-full text-xs text-slate-400">{((card.rate ?? (card.minimumRate === card.maximumRate ? card.minimumRate : null)) == null) ? 'Set one fixed rate in Edit rate before publishing.' : 'Current base rate: ₹' + (card.rate ?? card.minimumRate).toFixed(2) + ' → customer / partner rate: ₹' + ((card.rate ?? card.minimumRate) * (1 + (Number(adjustmentInputs[card.id] ?? card.percentageAdjustment ?? 0) / 100))).toFixed(2) + ' per ' + card.unit.replaceAll('_', ' ')}</p>
          </div>
          <p className="text-xs text-slate-500">{card.notes}</p>
          <div className="flex flex-wrap gap-2"><button onClick={() => startEditing(card)} className="rounded-lg border border-blue-700 px-3 py-1.5 text-xs text-blue-300">Edit rate</button>{card.approvalStatus === 'draft' && <button onClick={() => void changeStatus(card, 'approved')} className="rounded-lg bg-emerald-700 px-3 py-1.5 text-xs font-bold">Approve</button>}{card.approvalStatus !== 'retired' && <button onClick={() => void changeStatus(card, 'retired')} className="rounded-lg border border-rose-800 px-3 py-1.5 text-xs text-rose-300">Retire</button>}</div>
        </article>)}
      </div>
      <p className="text-[11px] text-amber-300">Only approved location-specific cards are used by customer quotes. Admin can change published rates; updated rates apply to future bookings while existing booking snapshots stay unchanged.</p>
    </section>
  );
};
