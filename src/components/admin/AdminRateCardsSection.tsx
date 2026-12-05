import React, { useCallback, useEffect, useState } from 'react';
import { addDoc, collection, getDocs, query, serverTimestamp, updateDoc, doc } from 'firebase/firestore';
import { auth, db, isFirebaseConfigured } from '../../lib/firebase';
import type { BillingUnit } from '../../data/pricing';
import { getBillingProfile } from '../../data/pricing';
import { INITIAL_SERVICES } from '../../data/mockData';
import type { LocationRateCard, RateApprovalStatus } from '../../data/rateCards';

const units: BillingUnit[] = ['per_visit', 'per_point', 'per_piece', 'per_hour', 'per_day', 'per_sqft', 'per_kg', 'per_km', 'per_trip', 'per_job', 'quote'];
const categories = ['electrician', 'plumber', 'technician', 'ac_repair', 'fridge_repair', 'appliance_repair', 'welder', 'mechanic', 'driver', 'tourist_guide', 'contractor', 'bike_taxi', 'kaamkaaj_partner', 'house_cleaning', 'cook', 'laundry', 'maid', 'carpenter', 'painter', 'gardener', 'pest_control', 'house_shifting', 'car_wash', 'transport'];

const blank = {
  state: 'Madhya Pradesh', district: 'Indore', city: '', tehsil: '',
  serviceCategory: 'electrician', serviceId: '', unit: 'per_visit' as BillingUnit,
  minimumRate: '200', maximumRate: '600', minimumCharge: '200', baseFee: '0',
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
  const [authorized, setAuthorized] = useState(false);
  const [message, setMessage] = useState('');
  const [error, setError] = useState('');

  const loadCards = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const user = auth.currentUser;
      if (!user) throw new Error('Admin Firebase session missing. Please sign in again.');
      const token = await user.getIdTokenResult(true);
      if (token.claims.admin !== true) throw new Error('Server-verified admin custom claim is required.');
      setAuthorized(true);
      const snapshot = await getDocs(query(collection(db, 'rate_cards')));
      setCards(snapshot.docs.map(item => ({ id: item.id, ...item.data() } as LocationRateCard))
        .sort((a, b) => b.effectiveFrom.localeCompare(a.effectiveFrom)));
    } catch (e) {
      setAuthorized(false);
      setError(e instanceof Error ? e.message : 'Rate cards could not be loaded.');
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => { if (isFirebaseConfigured) void loadCards(); }, [loadCards]);


  // Seed one numeric, editable rate card for every active service item.
  // The initial catalogue uses the existing service startingPrice where available;
  // zero/quote-only legacy entries receive a category baseline so no active item is left unpriced.
  const seedCompleteNumericCatalogue = async () => {
    setMessage('');
    setError('');
    try {
      const user = auth.currentUser;
      if (!user) throw new Error('Please sign in again.');
      const token = await user.getIdTokenResult(true);
      if (token.claims.admin !== true) throw new Error('Admin custom claim is required.');
      const categoryBase: Record<string, number> = {
        electrician: 299, plumber: 299, ac_repair: 499, fridge_repair: 399,
        appliance_repair: 299, technician: 299, welder: 500, mechanic: 299,
        driver: 180, tourist_guide: 500, contractor: 1000, bike_taxi: 7,
        kaamkaaj_partner: 199, house_cleaning: 499, cook: 249, laundry: 40,
        maid: 199, carpenter: 299, painter: 8, gardener: 199,
        pest_control: 899, house_shifting: 3200, car_wash: 149, transport: 250
      };
      const sourceCheckedAt = new Date().toISOString();
      const effectiveFrom = new Date().toISOString().slice(0, 10);
      const snapshot = await getDocs(query(collection(db, 'rate_cards')));
      const existing = new Map<string, { id: string; status: unknown }>(snapshot.docs.map(d => {
        const x = d.data();
        return [[x.state, x.district, x.serviceCategory, x.serviceId || ''].join('|').toLowerCase(), { id: d.id, status: x.approvalStatus }] as const;
      }));
      let created = 0;
      let updated = 0;
      for (const service of INITIAL_SERVICES) {
        const profile = getBillingProfile(service);
        const unit: BillingUnit = profile.unit === 'quote' ? 'per_job' : profile.unit;
        const raw = Number(service.startingPrice);
        const minimumRate = Number.isFinite(raw) && raw > 0 ? raw : (categoryBase[service.category] || 299);
        const maximumRate = Math.max(minimumRate, Math.round(minimumRate * 1.2));
        const key = ['Madhya Pradesh', 'Indore', service.category, service.id].join('|').toLowerCase();
        const prior = existing.get(key);
        if (prior?.status === 'retired') continue;
        const payload = {
          state: 'Madhya Pradesh', district: 'Indore', city: 'Indore', tehsil: null,
          serviceCategory: service.category, serviceId: service.id, unit, currency: 'INR',
          minimumRate, maximumRate, minimumCharge: minimumRate, baseFee: 0,
          materialsIncluded: false, approvalStatus: 'approved' as RateApprovalStatus,
          effectiveFrom, effectiveTo: null,
          sourceName: 'KamXApp initial editable service catalogue',
          sourceUrl: null, sourceCheckedAt,
          notes: 'Initial numeric catalogue rate for app-wide item-wise billing. Based on the existing service starting price where present; category baseline used where the legacy item had no price. Admin can edit rates at any time. Materials/parts are customer-supplied or separately itemised. This is an initial operational rate, not a claim of independently verified market tariff.',
          approvedBy: user.uid, approvedAt: serverTimestamp(),
          updatedBy: user.uid, updatedAt: serverTimestamp()
        };
        if (prior) {
          await updateDoc(doc(db, 'rate_cards', prior.id), payload);
          updated++;
        } else {
          await addDoc(collection(db, 'rate_cards'), { ...payload, createdBy: user.uid, createdAt: serverTimestamp() });
          created++;
        }
      }
      setMessage('Complete numeric Indore catalogue saved: ' + created + ' new service rates and ' + updated + ' updated rates. Every active service item now has its own editable numeric rate; retired cards were left untouched.');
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
      const user = auth.currentUser;
      if (!user) throw new Error('Please sign in again.');
      const token = await user.getIdTokenResult(true);
      if (token.claims.admin !== true) throw new Error('Admin custom claim is missing.');
      const min = Number(form.minimumRate);
      const max = Number(form.maximumRate);
      const charge = Number(form.minimumCharge);
      const base = Number(form.baseFee || 0);
      if (!form.state.trim() || !form.district.trim() || !form.serviceCategory || !form.sourceName.trim()) throw new Error('State, district, category and source are required.');
      if (![min, max, charge, base].every(n => Number.isFinite(n) && n >= 0) || max < min) throw new Error('Enter valid rates. Maximum must be at least the minimum.');
      if (!/^\d{4}-\d{2}-\d{2}$/.test(form.effectiveFrom) || (form.effectiveTo && form.effectiveTo < form.effectiveFrom)) throw new Error('Check the effective dates.');
      const payload = {
        state: form.state.trim(), district: form.district.trim(), city: form.city.trim() || null,
        tehsil: form.tehsil.trim() || null, serviceCategory: form.serviceCategory,
        serviceId: form.serviceId.trim() || null, unit: form.unit, currency: 'INR',
        minimumRate: min, maximumRate: max, minimumCharge: charge, baseFee: base,
        materialsIncluded: false, approvalStatus: 'approved' as RateApprovalStatus,
        effectiveFrom: form.effectiveFrom, effectiveTo: form.effectiveTo || null,
        sourceName: form.sourceName.trim(), sourceUrl: form.sourceUrl.trim() || null,
        sourceCheckedAt: new Date().toISOString(), notes: form.notes.trim(),
        approvedBy: user.uid, approvedAt: serverTimestamp(),
        createdBy: user.uid, createdAt: serverTimestamp()
      };
      if (editingCardId) {
        await updateDoc(doc(db, 'rate_cards', editingCardId), {
          ...payload,
          approvalStatus: 'approved',
          updatedBy: user.uid,
          updatedAt: serverTimestamp(),
          approvedBy: user.uid,
          approvedAt: serverTimestamp()
        });
        setMessage('Rate card updated and approved. The new rate applies to future bookings; existing booking price snapshots remain unchanged.');
        setEditingCardId(null);
      } else {
        await addDoc(collection(db, 'rate_cards'), payload);
        setMessage('Numeric rate saved and approved. It is now available for matching new bookings.');
      }
      setForm(blank);
      await loadCards();
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Draft could not be saved.');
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
      unit: card.unit,
      minimumRate: String(card.minimumRate),
      maximumRate: String(card.maximumRate),
      minimumCharge: String(card.minimumCharge),
      baseFee: String(card.baseFee || 0),
      materialsIncluded: false,
      effectiveFrom: card.effectiveFrom,
      effectiveTo: card.effectiveTo || '',
      sourceName: card.sourceName || '',
      sourceUrl: card.sourceUrl || '',
      notes: card.notes || ''
    });
    setMessage('Editing selected rate card. Saving changes will publish the approved numeric rate for future bookings.');
    setError('');
  };

  const applyPercentageAdjustment = async (card: LocationRateCard) => {
    setMessage(''); setError('');
    try {
      const user = auth.currentUser;
      if (!user) throw new Error('Please sign in again.');
      const token = await user.getIdTokenResult(true);
      if (token.claims.admin !== true) throw new Error('Admin custom claim is missing.');
      const percent = Number(adjustmentInputs[card.id] ?? String(card.percentageAdjustment ?? 0));
      if (!Number.isFinite(percent) || percent < -100 || percent > 0) throw new Error('Rate decrease must be between 0% and 100%.');
      await updateDoc(doc(db, 'rate_cards', card.id), { percentageAdjustment: percent, adjustmentUpdatedBy: user.uid, adjustmentUpdatedAt: serverTimestamp(), updatedAt: serverTimestamp() });
      setMessage(Math.abs(percent) + '% rate decrease saved. New customer quotes and partner job rates use the reduced rate; existing booking price snapshots stay unchanged.');
      await loadCards();
    } catch (e) { setError(e instanceof Error ? e.message : 'Percentage adjustment could not be saved.'); }
  };

  const changeStatus = async (card: LocationRateCard, status: RateApprovalStatus) => {
    setMessage('');
    setError('');
    try {
      const user = auth.currentUser;
      if (!user) throw new Error('Please sign in again.');
      const token = await user.getIdTokenResult(true);
      if (token.claims.admin !== true) throw new Error('Admin custom claim is missing.');
      const extra = status === 'approved'
        ? { approvedBy: user.uid, approvedAt: new Date().toISOString() }
        : { retiredAt: new Date().toISOString() };
      await updateDoc(doc(db, 'rate_cards', card.id), {
        approvalStatus: status, ...extra, updatedAt: serverTimestamp()
      });
      setMessage(status === 'approved'
        ? 'Rate card approved in Firestore. Rate is now active for customer quotes and can be edited by Admin.'
        : 'Rate card moved to ' + status + '.');
      await loadCards();
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Rate card status could not be changed.');
    }
  };

  if (!isFirebaseConfigured) return <div className="rounded-xl border border-amber-700 bg-amber-950/30 p-4 text-sm text-amber-200">Firebase environment is not configured. Rate-card management is disabled; no local/mock save is performed.</div>;

  return (
    <section className="space-y-4 text-slate-100">
      <div className="rounded-xl border border-blue-800 bg-slate-950 p-4">
        <h3 className="text-base font-bold">Location-wise Service Rate Cards</h3>
        <p className="mt-1 text-xs text-slate-400">Create and adjust numeric service rates. Approved rates are used for new bookings. Specificity: Tehsil → City → District → State.</p>
        <p className="mt-2 text-xs">Admin claim: <span className={authorized ? 'text-emerald-400' : 'text-amber-300'}>{authorized ? 'verified' : 'not verified yet'}</span></p>
      </div>

      <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-amber-800 bg-amber-950/20 p-4">
        <div><h4 className="text-sm font-bold">Indore numeric service rates</h4><p className="mt-1 text-xs text-slate-400">Every active service item receives an editable numeric rate. These initial operating rates are editable by Admin; materials remain customer-supplied or separately itemised.</p></div>
        <button type="button" disabled={loading || !authorized} onClick={() => void seedCompleteNumericCatalogue()} className="rounded-lg bg-emerald-700 px-3 py-2 text-xs font-bold text-white disabled:opacity-50">Create complete numeric service rates</button>
      </div>

      <form onSubmit={saveDraft} className="grid grid-cols-1 gap-3 rounded-xl border border-slate-800 bg-slate-950 p-4 md:grid-cols-2">
        <h4 className="md:col-span-2 text-sm font-bold">Add or edit numeric rate</h4>
        {([
          ['state', 'State'], ['district', 'District'], ['city', 'City (optional)'], ['tehsil', 'Tehsil (optional)'],
          ['sourceName', 'Source / quotation reference'], ['sourceUrl', 'Source URL (optional)']
        ] as const).map(([key, title]) => <label key={key}><span className={labelClass}>{title}</span><input className={inputClass} value={form[key]} onChange={e => setForm(p => ({ ...p, [key]: e.target.value }))} /></label>)}
        <label><span className={labelClass}>Partner/service category</span><select className={inputClass} value={form.serviceCategory} onChange={e => setForm(p => ({ ...p, serviceCategory: e.target.value, serviceId: '' }))}>{categories.map(c => <option key={c} value={c}>{c.replaceAll('_', ' ')}</option>)}</select></label>
        <label><span className={labelClass}>Specific work item (optional; blank = category-wide rate)</span><select className={inputClass} value={form.serviceId} onChange={e => {
          const serviceId = e.target.value;
          const selected = INITIAL_SERVICES.find(item => item.id === serviceId);
          setForm(p => ({ ...p, serviceId, ...(selected ? { unit: getBillingProfile(selected).unit } : {}) }));
        }}><option value="">All work items in this category</option>{INITIAL_SERVICES.filter(item => item.category === form.serviceCategory).map(item => <option key={item.id} value={item.id}>{item.title} · {item.hindiTitle || ''}</option>)}</select></label>
        <label><span className={labelClass}>Billing unit</span><select className={inputClass} value={form.unit} onChange={e => setForm(p => ({ ...p, unit: e.target.value as BillingUnit }))}>{units.map(u => <option key={u} value={u}>{u.replaceAll('_', ' ')}</option>)}</select></label>
        {([
          ['minimumRate', 'Minimum rate (₹)'], ['maximumRate', 'Maximum rate (₹)'], ['minimumCharge', 'Minimum customer charge (₹)'], ['baseFee', 'Base fee (₹)']
        ] as const).map(([key, title]) => <label key={key}><span className={labelClass}>{title}</span><input required type="number" min="0" step="0.01" className={inputClass} value={form[key]} onChange={e => setForm(p => ({ ...p, [key]: e.target.value }))} /></label>)}
        <label><span className={labelClass}>Effective from</span><input required type="date" className={inputClass} value={form.effectiveFrom} onChange={e => setForm(p => ({ ...p, effectiveFrom: e.target.value }))} /></label>
        <label><span className={labelClass}>Effective to (optional)</span><input type="date" className={inputClass} value={form.effectiveTo} onChange={e => setForm(p => ({ ...p, effectiveTo: e.target.value }))} /></label>
        <div className="md:col-span-2 rounded-lg border border-amber-800 bg-amber-950/30 p-3 text-xs text-amber-200"><strong>Material policy:</strong> Materials are not included in the service rate. The customer must supply all required materials.</div>
        <label className="md:col-span-2"><span className={labelClass}>Notes / exclusions / evidence details</span><textarea className={inputClass} rows={2} value={form.notes} onChange={e => setForm(p => ({ ...p, notes: e.target.value }))} /></label>
        <div className="md:col-span-2 flex flex-wrap items-center gap-2"><button disabled={loading} className="rounded-lg bg-blue-600 px-4 py-2 text-sm font-bold disabled:opacity-50">{editingCardId ? 'Save approved rate changes' : 'Save approved rate'}</button>{editingCardId && <button type="button" onClick={() => { setEditingCardId(null); setForm(blank); }} className="rounded-lg border border-slate-700 px-4 py-2 text-sm">Cancel edit</button>}<button type="button" onClick={() => void loadCards()} className="rounded-lg border border-slate-700 px-4 py-2 text-sm">Refresh</button></div>
      </form>

      {message && <p role="status" className="rounded-lg border border-emerald-800 bg-emerald-950/30 p-3 text-xs text-emerald-300">{message}</p>}
      {error && <p role="alert" className="rounded-lg border border-rose-800 bg-rose-950/30 p-3 text-xs text-rose-300">{error}</p>}
      <div className="space-y-2">
        <div className="flex items-center justify-between"><h4 className="text-sm font-bold">Saved rate cards ({cards.length})</h4><span className="text-xs text-slate-400">{loading ? 'Loading…' : 'Firestore records'}</span></div>
        {cards.length === 0 && !loading && <p className="rounded-lg border border-slate-800 p-4 text-xs text-slate-400">No saved rate cards yet. Add a draft above.</p>}
        {cards.map(card => <article key={card.id} className="space-y-2 rounded-xl border border-slate-800 bg-slate-950 p-3">
          <div className="flex flex-wrap items-start justify-between gap-2"><div><h5 className="text-sm font-bold">{card.serviceCategory.replaceAll('_', ' ')} · {card.serviceId || 'All services'} · ₹{card.minimumRate}–₹{card.maximumRate}/{card.unit.replaceAll('_', ' ')}</h5><p className="text-xs text-slate-400">{[card.tehsil, card.city, card.district, card.state].filter(Boolean).join(' · ')}</p></div><span className={card.approvalStatus === 'approved' ? 'rounded-full bg-emerald-950 px-2 py-1 text-xs text-emerald-300' : 'rounded-full bg-amber-950 px-2 py-1 text-xs text-amber-300'}>{card.approvalStatus}</span></div>
          <p className="text-xs text-slate-400">Source: {card.sourceName} · Effective {card.effectiveFrom}{card.effectiveTo ? ' to ' + card.effectiveTo : ''}</p>
          <div className="flex flex-wrap items-end gap-2 rounded-lg border border-slate-800 p-2">
            <label className="min-w-36 flex-1"><span className={labelClass}>Admin rate decrease (%)</span><input aria-label={'Rate decrease percentage for ' + card.serviceCategory} type="number" min="-100" max="0" step="0.1" className={inputClass} value={adjustmentInputs[card.id] ?? String(card.percentageAdjustment ?? 0)} onChange={e => setAdjustmentInputs(p => ({ ...p, [card.id]: e.target.value }))} /></label>
            <button type="button" disabled={loading || !authorized} onClick={() => void applyPercentageAdjustment(card)} className="rounded-lg bg-blue-700 px-3 py-2 text-xs font-bold disabled:opacity-50">Apply %</button>
            <p className="w-full text-xs text-slate-400">Customer / partner rate after {Math.abs(card.percentageAdjustment ?? 0)}% decrease: ₹{(card.minimumRate * (1 + (card.percentageAdjustment ?? 0) / 100)).toFixed(2)}–₹{(card.maximumRate * (1 + (card.percentageAdjustment ?? 0) / 100)).toFixed(2)}/{card.unit.replaceAll('_', ' ')}</p>
          </div>
          <p className="text-xs text-slate-500">{card.notes}</p>
          <div className="flex flex-wrap gap-2"><button onClick={() => startEditing(card)} className="rounded-lg border border-blue-700 px-3 py-1.5 text-xs text-blue-300">Edit rate</button>{card.approvalStatus === 'draft' && <button onClick={() => void changeStatus(card, 'approved')} className="rounded-lg bg-emerald-700 px-3 py-1.5 text-xs font-bold">Approve</button>}{card.approvalStatus !== 'retired' && <button onClick={() => void changeStatus(card, 'retired')} className="rounded-lg border border-rose-800 px-3 py-1.5 text-xs text-rose-300">Retire</button>}</div>
        </article>)}
      </div>
      <p className="text-[11px] text-amber-300">Only approved location-specific cards are used by customer quotes. Admin can change published rates; updated rates apply to future bookings while existing booking snapshots stay unchanged.</p>
    </section>
  );
};
