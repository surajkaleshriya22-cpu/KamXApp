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
        return [[x.state, x.district, x.serviceCategory, x.serviceId || '', x.unit].join('|').toLowerCase(), { id: d.id, status: x.approvalStatus }] as const;
      }));
      let created = 0;
      let updated = 0;
      for (const service of INITIAL_SERVICES) {
        const profile = getBillingProfile(service);
        const unit: BillingUnit = profile.unit === 'quote' ? 'per_job' : profile.unit;
        const raw = Number(service.startingPrice);
        const minimumRate = Number.isFinite(raw) && raw > 0 ? raw : (categoryBase[service.category] || 299);
        const maximumRate = Math.max(minimumRate, Math.round(minimumRate * 1.2));
        const key = ['Madhya Pradesh', 'Indore', service.category, service.id, unit].join('|').toLowerCase();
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
        materialsIncluded: false, approvalStatus: 'draft' as RateApprovalStatus,
        effectiveFrom: form.effectiveFrom, effectiveTo: form.effectiveTo || null,
        sourceName: form.sourceName.trim(), sourceUrl: form.sourceUrl.trim() || null,
        sourceCheckedAt: new Date().toISOString(), notes: form.notes.trim(),
        createdBy: user.uid, createdAt: serverTimestamp()
      };
      if (editingCardId) {
        await updateDoc(doc(db, 'rate_cards', editingCardId), {
          ...payload,
          approvalStatus: 'draft',
          updatedBy: user.uid,
          updatedAt: serverTimestamp(),
          approvedBy: null,
          approvedAt: null
        });
        setMessage('Rate card updated and returned to Draft. Re-approval is required before customers can see the changed rate.');
        setEditingCardId(null);
      } else {
        await addDoc(collection(db, 'rate_cards'), payload);
        setMessage('Draft saved. It is NOT customer-publishable until an authorized admin approves it.');
      }
      setForm(blank);
      await loadCards();
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Draft could not be saved.');
    }
  };

  const addIndoreBenchmarkDrafts = async () => {
    setMessage('');
    setError('');
    try {
      const user = auth.currentUser;
      if (!user) throw new Error('Please sign in again.');
      const token = await user.getIdTokenResult(true);
      if (token.claims.admin !== true) throw new Error('Admin custom claim is required.');
      const sourceCheckedAt = new Date().toISOString();
      const rows = [
        { serviceCategory: 'electrician', serviceId: '', unit: 'per_visit' as BillingUnit, minimumRate: 299, maximumRate: 599, minimumCharge: 299, sourceName: 'Loknex + Service On Wheel Indore electrician pricing', sourceUrl: 'https://loknex.com/electrician-in-indore/', note: 'KamXApp proposed Indore visit/diagnosis band ₹299–₹599, raised above the low ₹149 entry listing. Local reference: visit ₹200–₹600; listed socket/switchboard work ₹200–₹300 and fan repair ₹300–₹400. Parts and defined repair labour remain itemised; admin must validate provider payout economics before approval.' },
        { serviceCategory: 'plumber', serviceId: '', unit: 'per_visit' as BillingUnit, minimumRate: 299, maximumRate: 599, minimumCharge: 299, sourceName: 'Loknex + Justdial Indore plumber visit benchmarks', sourceUrl: 'https://loknex.com/plumber-in-indore/', note: 'KamXApp proposed Indore visit/diagnosis band ₹299–₹599, replacing the too-low ₹149–₹360 draft. Local reference: visit ₹200–₹600; leak repair ₹300–₹1,500, drain cleaning ₹500–₹2,000 and pipe installation ₹1,000–₹5,000. Repair labour and materials must be separately itemised; admin must validate provider payout economics before approval.' },
        { serviceCategory: 'ac_repair', serviceId: 'ac-jet-clean', unit: 'per_job' as BillingUnit, minimumRate: 499, maximumRate: 810, minimumCharge: 499, sourceName: 'PlumberIndore + GenuineRate Indore AC service listings', sourceUrl: 'https://www.plumberindore.in/appliance/ac-repair', note: 'Indore published foam/jet service listings ₹499 and city benchmark ₹405–₹810 per AC. Confirm split/window type and scope.' },
        { serviceCategory: 'ac_repair', serviceId: 'ac-gas-charge', unit: 'per_job' as BillingUnit, minimumRate: 1499, maximumRate: 3150, minimumCharge: 1499, sourceName: 'PlumberIndore + GenuineRate Indore AC gas refill listings', sourceUrl: 'https://www.plumberindore.in/appliance/ac-repair', note: 'Published Indore gas refill offers start ₹1,499; city benchmark ₹2,250–₹3,150 for 1.5 ton R32 with leak check. Refrigerant type, tonnage and leak repair must be confirmed.' },
        { serviceCategory: 'ac_repair', serviceId: 'ac-pcb-repair', unit: 'per_job' as BillingUnit, minimumRate: 800, maximumRate: 2500, minimumCharge: 800, sourceName: 'HomeRepairPro Indore published AC repair pricing', sourceUrl: 'https://homerepairpro.in/indore/ac-repair', note: 'Published Indore PCB/compressor repair range ₹800–₹2,500; diagnosis and spare parts must be itemised. Final price after inspection.' },
        { serviceCategory: 'fridge_repair', serviceId: 'fridge-cooling-fix', unit: 'per_job' as BillingUnit, minimumRate: 299, maximumRate: 1350, minimumCharge: 299, sourceName: 'PlumberIndore + GenuineRate Indore refrigerator repair listings', sourceUrl: 'https://www.plumberindore.in/appliance/refrigerator', note: 'Published Indore fridge repair starts ₹299; city benchmark for non-gas repair ₹360–₹1,350. Compressor and parts excluded unless itemised.' },
        { serviceCategory: 'fridge_repair', serviceId: 'fridge-gas-charge', unit: 'per_job' as BillingUnit, minimumRate: 1260, maximumRate: 2250, minimumCharge: 1260, sourceName: 'GenuineRate Indore + PlumberIndore refrigerator pricing', sourceUrl: 'https://www.plumberindore.in/appliance/refrigerator', note: 'Indore researched benchmark ₹1,260–₹2,250 per fridge; a local listing advertises ₹1,299. Confirm refrigerant, leak repair and filter drier scope.' },
        { serviceCategory: 'fridge_repair', serviceId: 'fridge-defrost-timer', unit: 'per_job' as BillingUnit, minimumRate: 299, maximumRate: 699, minimumCharge: 299, sourceName: 'PlumberIndore Indore refrigerator repair listings', sourceUrl: 'https://www.plumberindore.in/appliance/refrigerator', note: 'Published Indore defrost/thermostat repair starts ₹299; advertised package ₹499–₹699. Parts and model-specific work extra.' },
        { serviceCategory: 'fridge_repair', serviceId: 'fridge-inverter-board', unit: 'per_job' as BillingUnit, minimumRate: 799, maximumRate: 1199, minimumCharge: 799, sourceName: 'PlumberIndore Indore refrigerator inverter PCB package', sourceUrl: 'https://www.plumberindore.in/appliance/refrigerator', note: 'Published Indore package ₹799–₹1,199 for inverter fridge PCB diagnosis/repair. Confirm model compatibility and whether component replacement is included; replacement boards and other parts must be separately itemised.' },
        { serviceCategory: 'ac_repair', serviceId: 'ac-install-shift', unit: 'per_job' as BillingUnit, minimumRate: 900, maximumRate: 1620, minimumCharge: 900, sourceName: 'GenuineRate Madhya Pradesh AC installation/uninstallation benchmark', sourceUrl: 'https://genuinerate.com/rates/madhya-pradesh', note: 'Published MP/Indore-adjusted benchmark: standard split AC installation ₹900–₹1,620 per unit, excluding extra copper pipe; uninstallation ₹360–₹810. This service combines uninstallation and bracket/installation scope, so admin must split or explicitly define which operation the approved price covers. Brackets, copper pipe, core cutting and other materials extra.' },
        { serviceCategory: 'electrician', serviceId: '', unit: 'per_point' as BillingUnit, minimumRate: 180, maximumRate: 350, minimumCharge: 299, sourceName: 'Indore electrician service listings + local labour benchmark', sourceUrl: 'https://www.plumberindore.in/', note: 'Proposed customer labour band for switch/light fitting per point. The Indore listing advertises electrician work from ₹149; local skilled electrician day labour is ₹687–₹923. Parts, concealed wiring and height work are extra; verify provider quotes before approval.' },
        { serviceCategory: 'electrician', serviceId: 'elec-switch', unit: 'per_point' as BillingUnit, minimumRate: 180, maximumRate: 350, minimumCharge: 299, sourceName: 'Indore switch socket board per-point labour proposal', sourceUrl: 'https://www.plumberindore.in/', note: 'Service-specific proposed labour band for Switch, Socket & Board Repair (elec-switch), ₹180–₹350 per point with ₹299 minimum charge. This is a research draft, not a verified tariff: admin must check current Indore electrician quotations, clarify what one point includes, partner payout and safety scope before approval. Switches, sockets, boards, wiring and other materials are customer-supplied / separately itemised.' },
        { serviceCategory: 'electrician', serviceId: 'elec-mcb', unit: 'per_job' as BillingUnit, minimumRate: 299, maximumRate: 599, minimumCharge: 299, sourceName: 'Bharat Services Indore electrician published menu', sourceUrl: 'https://bharatservices.co/indore/electricians', note: 'Published Indore MCB/fuse repair menu starts ₹299. Draft range extends to ₹599 for diagnosis/basic repair only; replacement MCB, DB components, rewiring and other materials separately itemised.' },
        { serviceCategory: 'electrician', serviceId: 'elec-light', unit: 'per_point' as BillingUnit, minimumRate: 199, maximumRate: 499, minimumCharge: 299, sourceName: 'Bharat Services Indore electrician published menu', sourceUrl: 'https://bharatservices.co/indore/electricians', note: 'Published Indore electrician menu lists light/chandelier fitting; proposed labour band ₹199–₹499 per point based on basic fitting scope. Heavy chandelier anchoring, ceiling cut-outs, fixtures and extra wiring excluded; confirm scope before approval.' },
        { serviceCategory: 'plumber', serviceId: 'plumb-tap', unit: 'per_job' as BillingUnit, minimumRate: 140, maximumRate: 360, minimumCharge: 299, sourceName: 'Solve24 Indore plumber price guide 2026', sourceUrl: 'https://solve24.in/plumber-in-indore', note: 'Published Indore labour estimate for tap/faucet replacement ₹140–₹360. KamXApp minimum visit charge proposed ₹299; customer-facing estimate must explain whether this covers one tap/washer repair or replacement labour. Tap and cartridge parts extra.' },
        { serviceCategory: 'plumber', serviceId: 'plumb-toilet', unit: 'per_job' as BillingUnit, minimumRate: 230, maximumRate: 630, minimumCharge: 299, sourceName: 'Solve24 Indore plumber price guide 2026', sourceUrl: 'https://solve24.in/plumber-in-indore', note: 'Published Indore toilet flush/seat repair labour range ₹230–₹630. Full WC replacement is a different scope and starts substantially higher; cistern parts, seat, valves and sealant separately itemised.' },
        { serviceCategory: 'plumber', serviceId: 'plumb-block', unit: 'per_job' as BillingUnit, minimumRate: 270, maximumRate: 810, minimumCharge: 299, sourceName: 'Solve24 Indore plumber price guide 2026', sourceUrl: 'https://solve24.in/plumber-in-indore', note: 'Published Indore drain/choke cleaning labour estimate ₹270–₹810; machine cleaning may cost more. Keep machine use, chemical use, access and severe blockage as separately approved add-ons.' },
        { serviceCategory: 'plumber', serviceId: 'plumb-leak', unit: 'per_job' as BillingUnit, minimumRate: 180, maximumRate: 540, minimumCharge: 299, sourceName: 'Solve24 Indore plumber price guide 2026', sourceUrl: 'https://solve24.in/plumber-in-indore', note: 'Published Indore simple leak detection/repair labour estimate ₹180–₹540. Concealed wall/ceiling leaks, tile removal and pipe replacement require inspection and separate itemised quote; materials extra.' },
        { serviceCategory: 'plumber', serviceId: 'plumb-tank', unit: 'per_job' as BillingUnit, minimumRate: 450, maximumRate: 1080, minimumCharge: 450, sourceName: 'Solve24 Indore plumber price guide 2026', sourceUrl: 'https://solve24.in/plumber-in-indore', note: 'Published Indore geyser installation labour ₹450–₹1,080 is a reference only and does not exactly match overhead tank/motor plumbing. Keep this draft unapproved until local partner quotes confirm the specific tank/float-valve/pump scope.' },
        { serviceCategory: 'appliance_repair', serviceId: 'washing-machine', unit: 'per_job' as BillingUnit, minimumRate: 300, maximumRate: 900, minimumCharge: 300, sourceName: 'THE Classy Indore appliance service menu', sourceUrl: 'https://theclassy.in/', note: 'Indore appliance provider publishes washing machine repair/service from ₹300. Upper band ₹900 is a proposed diagnosis/basic labour ceiling, not a published fixed tariff; model-specific parts, drum/motor and installation extra. Admin must confirm partner quotations before approval.' },
        { serviceCategory: 'appliance_repair', serviceId: 'microwave-repair', unit: 'per_job' as BillingUnit, minimumRate: 350, maximumRate: 900, minimumCharge: 350, sourceName: 'THE Classy Indore appliance service menu', sourceUrl: 'https://theclassy.in/', note: 'Indore appliance provider publishes microwave repair from ₹350. ₹900 upper band is a draft labour estimate pending local partner validation; magnetron, PCB, capacitor and other parts separately itemised.' },
        { serviceCategory: 'appliance_repair', serviceId: 'geyser-repair', unit: 'per_job' as BillingUnit, minimumRate: 300, maximumRate: 900, minimumCharge: 300, sourceName: 'THE Classy Indore appliance service menu', sourceUrl: 'https://theclassy.in/', note: 'Indore appliance provider publishes geyser service from ₹300. Upper band ₹900 is a draft labour estimate pending partner validation; heating element, thermostat, tank and electrical parts extra.' },
        { serviceCategory: 'appliance_repair', serviceId: 'ro-repair', unit: 'per_job' as BillingUnit, minimumRate: 350, maximumRate: 900, minimumCharge: 350, sourceName: 'THE Classy Indore appliance service menu', sourceUrl: 'https://theclassy.in/', note: 'Indore appliance provider publishes water purifier service from ₹350. Upper band ₹900 is a proposed labour range, not a published fixed price; filters, membrane, pump and consumables extra.' },
        { serviceCategory: 'appliance_repair', serviceId: 'chimney-repair', unit: 'per_job' as BillingUnit, minimumRate: 400, maximumRate: 1000, minimumCharge: 400, sourceName: 'THE Classy Indore appliance service menu', sourceUrl: 'https://theclassy.in/', note: 'Indore appliance provider publishes kitchen chimney service from ₹400. Upper band ₹1,000 is a draft labour estimate pending local partner validation; motor, PCB, filters and deep-cleaning chemicals extra.' },
        { serviceCategory: 'appliance_repair', serviceId: 'tv-repair', unit: 'per_job' as BillingUnit, minimumRate: 350, maximumRate: 1200, minimumCharge: 350, sourceName: 'THE Classy Indore appliance service menu', sourceUrl: 'https://theclassy.in/', note: 'No service-specific public Indore fixed tariff verified. This is a provisional diagnostic range only; panel, backlight, power board and replacement parts require inspection and a separate quote. Do not approve until local technician quotes are collected.' },
        { serviceCategory: 'electrician', serviceId: 'elec-fan', unit: 'per_piece' as BillingUnit, minimumRate: 199, maximumRate: 400, minimumCharge: 199, sourceName: 'Indore ceiling fan repair local published benchmarks', sourceUrl: 'https://www.serviceonwheel.com/indore/service/electrician.html', note: 'Research-only Indore fan repair labour band ₹199–₹400 per fan, cross-checked against PlumberIndore published ceiling fan repair starts ₹199 and Service On Wheel listing ₹300–₹400. Covers diagnosis/basic repair labour only; capacitor, bearing, winding, regulator, fan parts and additional wiring must be customer-supplied or separately itemised. Admin must verify local partner payout and scope before approval.' },
        { serviceCategory: 'electrician', serviceId: 'elec-fan-install', unit: 'per_piece' as BillingUnit, minimumRate: 249, maximumRate: 500, minimumCharge: 249, sourceName: 'Indore ceiling fan installation local published benchmarks', sourceUrl: 'https://www.serviceonwheel.com/indore/service/electrician.html', note: 'Research-only Indore ceiling fan installation labour band ₹249–₹500 per fan, cross-checked against Urbixa listed fan installation ₹249 and Service On Wheel listed ceiling fan fitting ₹400–₹500. Fan, downrod, hooks, regulator, extra wiring and electrical materials are excluded unless separately itemised. Admin must verify local partner payout and scope before approval.' },
        { serviceCategory: 'carpenter', serviceId: '', unit: 'per_job' as BillingUnit, minimumRate: 300, maximumRate: 800, minimumCharge: 300, sourceName: 'Loknex + PlumberIndore Indore carpenter listings', sourceUrl: 'https://loknex.com/carpenter-in-indore/', note: 'Indore small-repair visit benchmark ₹300–₹800; larger furniture/woodwork quoted after measurement. Hardware and wood are extra.' },
        { serviceCategory: 'painter', serviceId: '', unit: 'per_sqft' as BillingUnit, minimumRate: 30, maximumRate: 48, minimumCharge: 1000, sourceName: 'Yojo Indore construction labour rate guide', sourceUrl: 'https://yojoapp.com/en/labour-rates/indore/', note: 'Indore indicative painter labour ₹30–₹48 per sq ft. Paint, putty, primer, scaffolding and surface repair excluded unless itemised.' },
        { serviceCategory: 'driver', serviceId: '', unit: 'per_hour' as BillingUnit, minimumRate: 180, maximumRate: 300, minimumCharge: 720, sourceName: 'Solve24 Indore driver rates 2026', sourceUrl: 'https://solve24.in/faq/driver-in-indore', note: 'Proposed hourly equivalent of published Indore day-driver band ₹720–₹1,350/day. Minimum booking 4 hours; overtime, night allowance, fuel/tolls and outstation stay separate.' },
        { serviceCategory: 'bike_taxi', serviceId: '', unit: 'per_km' as BillingUnit, minimumRate: 6, maximumRate: 7, minimumCharge: 35, baseFee: 17, sourceName: 'Indore public bike-ride fare benchmark', sourceUrl: 'https://rideshareapp.in/cities/indore', note: 'Market reference: base fare about ₹17, ₹6–₹7/km plus time charge in published Indore ride fare table. KamXApp proposed fare is a draft; confirm driver payout, platform commission, waiting and applicable transport rules before approval. Do not copy competitor branding.' },
        { serviceCategory: 'pest_control', serviceId: '', unit: 'per_job' as BillingUnit, minimumRate: 899, maximumRate: 2100, minimumCharge: 899, sourceName: 'MM Pest Control Indore published package rates', sourceUrl: 'https://www.antitermite.in/state/Madhya-Pradesh/Indore', note: 'General pest control package rates published ₹899–₹2,100 across 1–5 BHK; cockroach and termite treatments have separate higher packages. Final price depends on BHK and treatment; chemicals and warranty scope must be stated.' },
        { serviceCategory: 'house_cleaning', serviceId: '', unit: 'per_job' as BillingUnit, minimumRate: 2250, maximumRate: 4500, minimumCharge: 2250, sourceName: 'Solve24 Indore cleaner price guide 2026', sourceUrl: 'https://solve24.in/prices/cleaner-in-indore', note: '2BHK deep-cleaning market band ₹2,250–₹4,500. Bathroom, kitchen, sofa and post-construction cleaning require separate measured/package cards; consumables inclusion must be stated.' },
        { serviceCategory: 'gardener', serviceId: '', unit: 'per_job' as BillingUnit, minimumRate: 200, maximumRate: 500, minimumCharge: 200, sourceName: 'ServiceOnWheel Indore gardening + local lawn maintenance guide', sourceUrl: 'https://www.serviceonwheel.com/indore/service/gardening.html', note: 'Proposed basic visit band ₹200–₹500; local gardening service indicates ₹200 inspection/visit floor, while monthly lawn maintenance commonly ₹1,500–₹5,000. Garden size and green-waste removal extra; verify before approval.' },
        { serviceCategory: 'house_shifting', serviceId: '', unit: 'per_trip' as BillingUnit, minimumRate: 3200, maximumRate: 7500, minimumCharge: 3200, sourceName: 'ShiftingApp Indore 2026 rate card', sourceUrl: 'https://shiftingapp.in/packers-and-movers-charges-indore', note: '1BHK local shifting package benchmark ₹3,200–₹7,500. This is a package estimate rather than a literal truck trip rate; require inventory, floor/lift, distance, packing and vehicle quote before approval.' },
        { serviceCategory: 'welder', serviceId: '', unit: 'per_kg' as BillingUnit, minimumRate: 40, maximumRate: 90, minimumCharge: 500, sourceName: '2026 welding and fabrication market guide', sourceUrl: 'https://solve24.in/blog/welder-salary-and-welding-charges-india-2026', note: 'Labour-only bulk fabrication benchmark ₹40–₹90/kg; small spot weld ₹150–₹600/job. Not an Indore-specific quote; material, design, transport and installation are extra. Require local fabricator quotations before approval.' },
        { serviceCategory: 'technician', serviceId: '', unit: 'per_job' as BillingUnit, minimumRate: 199, maximumRate: 399, minimumCharge: 199, sourceName: 'GenuineRate Indore appliance repair inspection benchmark', sourceUrl: 'https://genuinerate.com/rates/indore', note: 'Indore appliance repair inspection benchmark ₹179–₹360/visit; KamXApp rounds to ₹199–₹399 for technician diagnosis. Repair labour, gas and spare parts are separately itemised.' },
        { serviceCategory: 'mechanic', serviceId: '', unit: 'quote' as BillingUnit, minimumRate: 0, maximumRate: 0, minimumCharge: 0, sourceName: 'HamaraService Indore mechanic listing', sourceUrl: 'https://hamaraservice.com/services-in-indore', note: 'Draft quote-only: vehicle type, fault diagnosis, parts, towing and repair labour vary substantially. Admin must obtain local workshop quotations and approve an itemised estimate before this service is priced.' },
        { serviceCategory: 'cook', serviceId: '', unit: 'per_visit' as BillingUnit, minimumRate: 249, maximumRate: 450, minimumCharge: 249, sourceName: 'HamaraService Indore cook listing', sourceUrl: 'https://hamaraservice.com/services-in-indore', note: 'Indore cook listing starts at ₹249 per meal. KamXApp indicative ₹249–₹450 per meal/visit; number of people, meals, menu and groceries must be confirmed.' },
        { serviceCategory: 'laundry', serviceId: '', unit: 'per_kg' as BillingUnit, minimumRate: 40, maximumRate: 120, minimumCharge: 80, sourceName: 'Loknex + Washman + Justdial Indore laundry rates', sourceUrl: 'https://loknex.com/laundry-in-indore/', note: 'Indore wash-and-fold references ₹40–₹100/kg; wash-and-iron listings ₹70–₹120/kg. KamXApp band ₹40–₹120/kg. Dry cleaning, delicate garments, pickup and express delivery priced separately.' },
        { serviceCategory: 'maid', serviceId: '', unit: 'per_hour' as BillingUnit, minimumRate: 79, maximumRate: 250, minimumCharge: 79, sourceName: 'HamaraService Indore house maid listing', sourceUrl: 'https://hamaraservice.com/services-in-indore', note: 'Indicative ₹79–₹250 per hour; home size, task list, duration and frequency determine the final quote. Confirm the hourly scope locally before admin approval.' },
        { serviceCategory: 'kaamkaaj_partner', serviceId: '', unit: 'quote' as BillingUnit, minimumRate: 0, maximumRate: 0, minimumCharge: 0, requiresAdminQuote: true, sourceName: 'KamXApp measured household task quotation', sourceUrl: 'https://hamaraservice.com/services-in-indore', note: 'Draft only: sweeping, mopping, utensils, cooking, laundry and combined daily-help packages vary by home size, hours and frequency. Admin must add locally verified task-wise prices before approval.' },
        { serviceCategory: 'tourist_guide', serviceId: '', unit: 'quote' as BillingUnit, minimumRate: 0, maximumRate: 0, minimumCharge: 0, requiresAdminQuote: true, sourceName: 'KamXApp guide quotation required', sourceUrl: 'https://www.mptourism.com/', note: 'Draft only: quote by itinerary, duration, language, group size and guide credentials. Entry tickets, transport and meals are separate; obtain local guide quotations before approval.' },
        { serviceCategory: 'car_wash', serviceId: 'car-wash-exterior', unit: 'per_job' as BillingUnit, minimumRate: 299, maximumRate: 699, minimumCharge: 299, sourceName: 'Clean Hub India Indore doorstep car wash price list', sourceUrl: 'https://cleanhub4u.in/car-clean/indore.html', note: 'Indore listed doorstep exterior wash ₹299–₹699 by vehicle class. Hatchback at the lower end; SUV/luxury at the upper end. Water, power, consumables and travel inclusion must be confirmed with the local partner.' },
        { serviceCategory: 'car_wash', serviceId: 'car-wash-bike', unit: 'per_job' as BillingUnit, minimumRate: 149, maximumRate: 248, minimumCharge: 149, sourceName: 'Kleaners India one-time bike wash pricing', sourceUrl: 'https://kleaners.in/services', note: 'Published one-time bike/scooter wash benchmark ₹149, express ₹248. Proposed local band ₹149–₹248; validate availability, water and travel cost before approval.' },
        { serviceCategory: 'car_wash', serviceId: 'car-wash-interior', unit: 'per_job' as BillingUnit, minimumRate: 499, maximumRate: 1499, minimumCharge: 499, sourceName: 'Clean Hub India Indore interior cleaning price list', sourceUrl: 'https://cleanhub4u.in/car-clean/indore.html', note: 'Indore listed vacuum/basic interior service around ₹499–₹899 and deeper cleaning up to ₹1,499 by vehicle class. Stain extraction and special chemicals must be itemised.' },
        { serviceCategory: 'car_wash', serviceId: 'car-wash-full-service', unit: 'per_job' as BillingUnit, minimumRate: 549, maximumRate: 1499, minimumCharge: 549, sourceName: 'Clean Hub India Indore full wash and interior package', sourceUrl: 'https://cleanhub4u.in/car-clean/indore.html', note: 'Indore listed exterior plus interior packages roughly ₹549–₹1,499 by vehicle class. Confirm vehicle class and included services; polishing, wax and detailing are separate.' },
        { serviceCategory: 'car_wash', serviceId: 'car-wash-detailing', unit: 'quote' as BillingUnit, minimumRate: 0, maximumRate: 0, minimumCharge: 0, requiresAdminQuote: true, sourceName: 'India 2026 vehicle detailing market guide', sourceUrl: 'https://findservice.in/blog/vehicle-wash-cost-in-india-2026-price-guide/', note: 'Quote after inspection. 2026 India guide places full detailing broadly around ₹1,500–₹6,000 depending on vehicle size and scope; polishing, paint correction and coating must be itemised.' },
        { serviceCategory: 'transport', serviceId: 'transport-pickup', unit: 'per_km' as BillingUnit, minimumRate: 25, maximumRate: 50, minimumCharge: 250, baseFee: 250, sourceName: 'Mini truck and pickup 2026 per-km market benchmark', sourceUrl: 'https://shiftcompare.in/mini-truck-shifting-charges-per-km/', note: '2026 market reference for Tata Ace/pickup is ₹25–₹50/km after a minimum trip charge. ₹250 is a proposed base/minimum only; confirm local vehicle, minimum distance, waiting, empty return, tolls and helper charges.' },
        { serviceCategory: 'transport', serviceId: 'transport-mini-truck', unit: 'per_km' as BillingUnit, minimumRate: 25, maximumRate: 50, minimumCharge: 250, baseFee: 250, sourceName: 'Mini truck and pickup 2026 per-km market benchmark', sourceUrl: 'https://shiftcompare.in/mini-truck-shifting-charges-per-km/', note: '2026 Tata Ace/mini truck benchmark ₹25–₹50/km after a minimum trip charge. This is vehicle-only indicative pricing; loading, unloading, helpers, waiting, tolls and GST must be itemised.' },
        { serviceCategory: 'transport', serviceId: 'transport-auto-loader', unit: 'quote' as BillingUnit, minimumRate: 0, maximumRate: 0, minimumCharge: 0, requiresAdminQuote: true, sourceName: 'Local goods auto transport quote required', sourceUrl: 'https://www.movingsolutions.in/tata-ace-chota-hathi-for-shifting-in-bhopal.html', note: 'Quote by load, legal vehicle capacity, distance and waiting. A Bhopal provider listing shows mini goods vehicle examples from ₹250 base plus ₹25/km for Tata Ace; do not apply as a universal tariff.' },
        { serviceCategory: 'transport', serviceId: 'transport-tempo', unit: 'quote' as BillingUnit, minimumRate: 0, maximumRate: 0, minimumCharge: 0, requiresAdminQuote: true, sourceName: 'India vehicle-wise local transport pricing guide', sourceUrl: 'https://www.shiftingapp.in/packers-and-movers-charges', note: 'Quote by vehicle size and load. Published reference lists Tata Ace local trips ₹1,500–₹2,500 and 14-ft truck ₹2,500–₹4,500; labour, tolls, packing and GST may be extra.' },
        { serviceCategory: 'contractor', serviceId: '', unit: 'quote' as BillingUnit, minimumRate: 0, maximumRate: 0, minimumCharge: 0, requiresAdminQuote: true, sourceName: 'Indore measured BOQ quotation required', sourceUrl: 'https://genuinerate.com/rates/indore', note: 'Draft only: civil, renovation and installation work requires site measurement and itemised BOQ. Material grade, labour, transport and taxes must be specified before admin approval.' },
      ];
      // Ensure every active catalog service gets its own Indore review row.
      // If a service-specific verified benchmark is unavailable, keep it quote-only
      // rather than copying an unrelated category price or inventing a tariff.
      const explicitlyCoveredServiceIds = new Set(rows.map(row => row.serviceId).filter(Boolean));
      const catalogReviewRows = INITIAL_SERVICES
        .filter(service => !explicitlyCoveredServiceIds.has(service.id))
        .map(service => ({
          serviceCategory: service.category,
          serviceId: service.id,
          unit: 'quote' as BillingUnit,
          minimumRate: 0,
          maximumRate: 0,
          minimumCharge: 0,
          sourceName: 'KamXApp Indore service-wise admin quotation review',
          sourceUrl: '',
          note: `Service-specific Indore price not yet verified for "${service.title}". Admin must obtain local provider quotations and define the exact unit, labour scope, minimum charge, materials/parts and partner payout before publishing a fixed rate.`,
          requiresAdminQuote: true
        }));
      const allDraftRows = [...rows, ...catalogReviewRows];
      const snapshot = await getDocs(query(collection(db, 'rate_cards')));
      const existing = new Map<string, { id: string; approvalStatus?: string }>(snapshot.docs.map(d => {
        const x = d.data();
        const key = [x.state,x.district,x.serviceCategory,x.serviceId||'',x.unit,x.sourceName].join('|').toLowerCase();
        return [key, { id: d.id, approvalStatus: typeof x.approvalStatus === 'string' ? x.approvalStatus : undefined }] as const;
      }));
      let drafted = 0;
      let unchanged = 0;
      for (const row of allDraftRows) {
        const key = ['Madhya Pradesh','Indore',row.serviceCategory,row.serviceId||'',row.unit,row.sourceName].join('|').toLowerCase();
        const prior = existing.get(key);
        if (prior?.approvalStatus === 'approved' || prior?.approvalStatus === 'retired') { unchanged++; continue; }
        const payload = {
          state: 'Madhya Pradesh', district: 'Indore', city: null, tehsil: null,
          serviceCategory: row.serviceCategory, serviceId: row.serviceId || null, unit: row.unit, currency: 'INR',
          minimumRate: row.minimumRate, maximumRate: row.maximumRate, minimumCharge: row.minimumCharge, baseFee: ('baseFee' in row ? row.baseFee : 0) || 0, materialsIncluded: false,
          approvalStatus: 'draft' as RateApprovalStatus, effectiveFrom: new Date().toISOString().slice(0,10), effectiveTo: null,
          sourceName: row.sourceName, sourceUrl: row.sourceUrl, sourceCheckedAt,
          notes: row.note + ' Research-only proposed Indore range. NOT customer-publishable until an admin verifies local provider quotes, scope, unit and partner economics, then explicitly approves this card. Parts, materials and out-of-scope work must be itemised.',
          updatedBy: user.uid, updatedAt: serverTimestamp()
        };
        if (prior) {
          await updateDoc(doc(db, 'rate_cards', prior.id), payload);
        } else {
          await addDoc(collection(db, 'rate_cards'), { ...payload, createdBy: user.uid, createdAt: serverTimestamp() });
        }
        drafted++;
      }
      setMessage(drafted + ' Indore research-based rate cards saved as Draft only; ' + unchanged + ' existing approved/retired cards left unchanged. No customer prices were published. Verify local quotations, service scope, billing unit and partner economics, then approve each card individually.');
      await loadCards();
    } catch(e) { setError(e instanceof Error ? e.message : 'Could not add Indore draft cards.'); }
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
    setMessage('Editing selected rate card. Saving changes will return it to Draft and require re-approval.');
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
        <p className="mt-1 text-xs text-slate-400">Create drafts, review their source, and approve only rates suitable for publication. Specificity: Tehsil → City → District → State.</p>
        <p className="mt-2 text-xs">Admin claim: <span className={authorized ? 'text-emerald-400' : 'text-amber-300'}>{authorized ? 'verified' : 'not verified yet'}</span></p>
      </div>

      <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-amber-800 bg-amber-950/20 p-4">
        <div><h4 className="text-sm font-bold">Indore market rates (review drafts)</h4><p className="mt-1 text-xs text-slate-400">Research-based proposed ranges for electrician, plumber, technician, AC, fridge, carpenter, painter, driver, bike taxi, laundry, pest control, deep cleaning, gardening, shifting, welding and other services. These are drafts only—not verified tariffs. Review local quotations, service scope, billing unit and partner economics before approving each rate card.</p></div>
        <button type="button" disabled={loading || !authorized} onClick={() => void addIndoreBenchmarkDrafts()} className="rounded-lg border border-amber-600 px-3 py-2 text-xs font-bold text-amber-200 disabled:opacity-50">Save Indore rate drafts</button>
        <button type="button" disabled={loading || !authorized} onClick={() => void seedCompleteNumericCatalogue()} className="rounded-lg bg-emerald-700 px-3 py-2 text-xs font-bold text-white disabled:opacity-50">Create complete numeric service rates</button>
      </div>

      <form onSubmit={saveDraft} className="grid grid-cols-1 gap-3 rounded-xl border border-slate-800 bg-slate-950 p-4 md:grid-cols-2">
        <h4 className="md:col-span-2 text-sm font-bold">New rate card draft</h4>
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
        <div className="md:col-span-2 flex flex-wrap items-center gap-2"><button disabled={loading} className="rounded-lg bg-blue-600 px-4 py-2 text-sm font-bold disabled:opacity-50">{editingCardId ? 'Save changes as Draft' : 'Save as draft'}</button>{editingCardId && <button type="button" onClick={() => { setEditingCardId(null); setForm(blank); }} className="rounded-lg border border-slate-700 px-4 py-2 text-sm">Cancel edit</button>}<button type="button" onClick={() => void loadCards()} className="rounded-lg border border-slate-700 px-4 py-2 text-sm">Refresh</button></div>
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
      <p className="text-[11px] text-amber-300">Only approved location-specific cards are used by customer quotes. Admin can change or retire published rates at any time; edited rates return to Draft until re-approved.</p>
    </section>
  );
};
