import React, { useEffect, useState, useRef } from 'react';
import { X, Calendar, Clock, MapPin, CheckCircle2, Shield, IndianRupee, AlertCircle, ArrowRight, Mic, MicOff, Loader2, Sparkles } from 'lucide-react';
import { ServiceItem, PaymentMethod, ServiceCategoryType } from '../../types';
import { useQuickFix } from '../../context/QuickFixContext';
import { PlaceAutocompleteInput } from '../maps/PlaceAutocompleteInput';
import { getIndiaBookingDate } from '../../utils/bookingDate';
import { auth } from '../../lib/firebase';
import { getBillingProfile } from '../../data/pricing';

interface ServiceBookingSheetProps {
  service: ServiceItem;
  onClose: () => void;
  onSuccess: (bookingId: string) => void;
}

export const ServiceBookingSheet: React.FC<ServiceBookingSheetProps> = ({ service, onClose, onSuccess }) => {
  const { customer, currentCity, services, commissionSettings, submitCustomerBooking } = useQuickFix();
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [stateName, setStateName] = useState('');
  const [districtName, setDistrictName] = useState('');
  const [tehsilName, setTehsilName] = useState('');
  const [basketLines, setBasketLines] = useState<{ serviceId: string; quantity: string }[]>([]);
  const [availablePartners, setAvailablePartners] = useState<any[]>([]);
  const [selectedPartnerId, setSelectedPartnerId] = useState('');
  const [isLoadingPartners, setIsLoadingPartners] = useState(false);
  const [partnerLoadError, setPartnerLoadError] = useState('');
  const [selectedWorkCategory, setSelectedWorkCategory] = useState<ServiceCategoryType | ''>('');
  const [serviceRateMap, setServiceRateMap] = useState<Record<string, { minimum: number; maximum: number; unit: string } | null>>({});
  const [additionalServiceId, setAdditionalServiceId] = useState('');
  const [rateQuote, setRateQuote] = useState<any>(null);
  const [quoteMessage, setQuoteMessage] = useState('');
  const [isLoadingQuote, setIsLoadingQuote] = useState(false);
  const [pendingBookingId, setPendingBookingId] = useState<string | null>(null);
  const [customerLocation, setCustomerLocation] = useState<{ latitude: number; longitude: number } | null>(null);
  const [locationStatus, setLocationStatus] = useState('');

  const dateOptions = [
    { label: 'Today', value: getIndiaBookingDate(0) },
    { label: 'Tomorrow', value: getIndiaBookingDate(1) },
    { label: 'Day After', value: getIndiaBookingDate(2) },
  ];
  const [selectedDate, setSelectedDate] = useState(dateOptions[0].value);
  const [selectedSlot, setSelectedSlot] = useState('Express (Within 45 Mins)');
  // Never invent a customer's service address. Only reuse an explicitly saved
  // address for the selected city; otherwise require a real address selection.
  const savedCityAddress =
    customer.addresses.find(a =>
      a.city.trim().toLowerCase() === currentCity.trim().toLowerCase() &&
      typeof a.addressLine === 'string' && a.addressLine.trim().length > 0
    )?.addressLine.trim() || '';

  const [selectedAddress, setSelectedAddress] = useState(savedCityAddress);
  const [customAddress, setCustomAddress] = useState('');
  const [isEditingAddress, setIsEditingAddress] = useState(!savedCityAddress);
  const [notes, setNotes] = useState('');
  const [paymentMethod, setPaymentMethod] = useState<PaymentMethod>('cash');

  const [isRecordingNote, setIsRecordingNote] = useState(false);
  const [isTranscribingNote, setIsTranscribingNote] = useState(false);
  const noteRecorderRef = useRef<MediaRecorder | null>(null);
  const noteAudioChunksRef = useRef<Blob[]>([]);

  const captureCustomerLocation = () => {
    if (!navigator.geolocation) {
      setLocationStatus('इस browser में GPS उपलब्ध नहीं है। कृपया GPS वाला फोन/browser इस्तेमाल करें।');
      return;
    }
    setLocationStatus('आपकी GPS लोकेशन ली जा रही है…');
    navigator.geolocation.getCurrentPosition(
      position => {
        setCustomerLocation({
          latitude: position.coords.latitude,
          longitude: position.coords.longitude
        });
        setLocationStatus('GPS लोकेशन मिल गई। अब सही service area के Channel Partners को request भेजी जा सकेगी।');
      },
      error => {
        setCustomerLocation(null);
        setLocationStatus(error.code === error.PERMISSION_DENIED
          ? 'GPS अनुमति नहीं मिली। Request भेजने के लिए location permission चालू करें।'
          : 'GPS लोकेशन नहीं मिली। फोन का Location चालू करके फिर कोशिश करें।');
      },
      { enableHighAccuracy: true, timeout: 15000, maximumAge: 60000 }
    );
  };

  useEffect(() => {
    let cancelled = false;
    const loadPartners = async () => {
      if (!customerLocation || !currentCity.trim()) {
        setAvailablePartners([]);
        setSelectedPartnerId('');
        return;
      }
      const user = auth.currentUser;
      if (!user) return;
      setIsLoadingPartners(true);
      setPartnerLoadError('');
      try {
        const token = await user.getIdToken();
        const params = new URLSearchParams({
          city: currentCity.trim(),
          lat: String(customerLocation.latitude),
          lng: String(customerLocation.longitude)
        });
        const response = await fetch('/api/customer/available-partners?' + params.toString(), {
          headers: { Authorization: 'Bearer ' + token }
        });
        const data = await response.json();
        if (!response.ok || !data.success || !Array.isArray(data.partners)) {
          throw new Error(data.error || 'Channel Partners could not be loaded.');
        }
        if (cancelled) return;
        setAvailablePartners(data.partners);
        setSelectedPartnerId('');
        setSelectedWorkCategory('');
        setBasketLines([]);
        if (data.partners.length === 0) setPartnerLoadError('आपके GPS क्षेत्र में अभी कोई approved और online Channel Partner उपलब्ध नहीं है।');
      } catch (error) {
        if (!cancelled) setPartnerLoadError(error instanceof Error ? error.message : 'Channel Partners could not be loaded.');
      } finally {
        if (!cancelled) setIsLoadingPartners(false);
      }
    };
    void loadPartners();
    return () => { cancelled = true; };
  }, [customerLocation, currentCity]);

  const selectedPartner = availablePartners.find(partner => partner.id === selectedPartnerId) || null;
  const partnerServices = selectedPartner
    ? services.filter(item => selectedPartner.categories.includes(item.category))
    : [];
  const partnerCategories = [...new Set(partnerServices.map(item => item.category))] as ServiceCategoryType[];
  const categoryServices = partnerServices.filter(item => !selectedWorkCategory || item.category === selectedWorkCategory);
  useEffect(() => {
    let cancelled = false;
    const loadCatalogueRates = async () => {
      if (!selectedPartnerId || !stateName.trim() || !districtName.trim() || !partnerServices.length) {
        setServiceRateMap({});
        return;
      }
      const user = auth.currentUser;
      if (!user) return;
      try {
        const token = await user.getIdToken();
        const entries = await Promise.all(partnerServices.map(async item => {
          const billing = getBillingProfile(item);
          const params = new URLSearchParams({
            state: stateName.trim(), district: districtName.trim(), city: currentCity,
            tehsil: tehsilName.trim(), serviceCategory: item.category, serviceId: item.id,
            unit: billing.unit === 'quote' ? 'per_job' : billing.unit, date: selectedDate, quantity: '1'
          });
          const response = await fetch('/api/rates/quote?' + params.toString(), {
            headers: { Authorization: 'Bearer ' + token }
          });
          const data = await response.json();
          return [item.id, response.ok && data.success
            ? { minimum: Number(data.quote.rateMinimum), maximum: Number(data.quote.rateMaximum), unit: billing.unit === 'quote' ? 'per_job' : billing.unit }
            : null] as const;
        }));
        if (!cancelled) setServiceRateMap(Object.fromEntries(entries));
      } catch {
        if (!cancelled) setServiceRateMap({});
      }
    };
    void loadCatalogueRates();
    return () => { cancelled = true; };
  }, [selectedPartnerId, stateName, districtName, tehsilName, selectedDate, currentCity, services]);


  const startNoteRecording = async () => {
    try {
      const stream = await navigator.mediaDevices.getUserMedia({ audio: true });
      noteAudioChunksRef.current = [];
      const recorder = new MediaRecorder(stream);
      noteRecorderRef.current = recorder;

      recorder.ondataavailable = (e) => {
        if (e.data.size > 0) noteAudioChunksRef.current.push(e.data);
      };

      recorder.onstop = async () => {
        stream.getTracks().forEach((t) => t.stop());
        const blob = new Blob(noteAudioChunksRef.current, { type: 'audio/webm' });
        setIsTranscribingNote(true);

        const reader = new FileReader();
        reader.readAsDataURL(blob);
        reader.onloadend = async () => {
          try {
            const base64Data = (reader.result as string).split(',')[1];
            const firebaseUser = auth.currentUser;
            if (!firebaseUser) {
              throw new Error('Please sign in again before using voice transcription.');
            }
            const idToken = await firebaseUser.getIdToken();
            const response = await fetch('/api/audio/transcribe', {
              method: 'POST',
              headers: {
                'Content-Type': 'application/json',
                Authorization: `Bearer ${idToken}`,
              },
              body: JSON.stringify({ audioBase64: base64Data, mimeType: 'audio/webm' }),
            });
            const data = await response.json();
            if (data.success && data.transcription) {
              setNotes((prev) => (prev ? `${prev} ${data.transcription}` : data.transcription));
            }
          } catch (err) {
            console.error('Note transcription error:', err);
          } finally {
            setIsTranscribingNote(false);
          }
        };
      };

      recorder.start();
      setIsRecordingNote(true);
    } catch (err) {
      console.warn('Microphone error:', err);
      alert('Microphone access required to record voice description.');
    }
  };

  const stopNoteRecording = () => {
    if (noteRecorderRef.current && isRecordingNote) {
      noteRecorderRef.current.stop();
      setIsRecordingNote(false);
    }
  };

  // The legacy amount is only an indicative starting figure until a verified local rate card is connected.
  const basketServices = basketLines.map(line => ({ ...line, service: services.find(item => item.id === line.serviceId) })).filter(line => line.service);
  const billingProfile = getBillingProfile(basketServices[0]?.service || service);
  const addBasketLine = () => {
    if (!additionalServiceId || basketLines.length >= 20 || !selectedPartner || !serviceRateMap[additionalServiceId]) { setQuoteMessage('इस काम का Admin-approved rate उपलब्ध होने और दिखाई देने के बाद ही इसे चुनें।'); return; }
    setBasketLines(current => [...current, { serviceId: additionalServiceId, quantity: '1' }]);
    setAdditionalServiceId('');
    setRateQuote(null);
    setQuoteMessage('');
  };
  const updateBasketQuantity = (index: number, value: string) => {
    setBasketLines(current => current.map((line, i) => i === index ? { ...line, quantity: value } : line));
    setRateQuote(null);
  };
  const removeBasketLine = (index: number) => {
    setBasketLines(current => current.filter((_, i) => i !== index));
    setRateQuote(null);
  };
  const basePrice = rateQuote?.allPriced ? rateQuote.totalMinimum : null;
  const quoteMaximum = rateQuote?.allPriced ? rateQuote.totalMaximum : null;
  const totalAmount = basePrice === null ? null : basePrice;

  const slotOptions = [
    'Express (Within 45 Mins)',
    '09:00 AM - 12:00 PM',
    '12:00 PM - 03:00 PM',
    '03:00 PM - 06:00 PM',
    '06:00 PM - 09:00 PM'
  ];


  const fetchRateQuote = async () => {
    if (!currentCity.trim() || !stateName.trim() || !districtName.trim() || basketServices.length !== basketLines.length) {
      setQuoteMessage('Total calculate karne ke liye City, State, District aur har work item select karein. Tehsil na mile to khaali chhod sakte hain.');
      return;
    }
    if (basketLines.some(line => !Number.isFinite(Number(line.quantity)) || Number(line.quantity) <= 0 || Number(line.quantity) > 100000)) {
      setQuoteMessage('Har item ki quantity 0 se zyada aur valid honi chahiye.');
      return;
    }
    const user = auth.currentUser;
    if (!user) {
      setQuoteMessage('Rate dekhne ke liye customer account se sign in karein.');
      return;
    }
    setIsLoadingQuote(true);
    setRateQuote(null);
    setQuoteMessage('');
    try {
      const token = await user.getIdToken();
      const results = await Promise.all(basketServices.map(async line => {
        const billing = getBillingProfile(line.service!);
        const params = new URLSearchParams({
          state: stateName.trim(), district: districtName.trim(), city: currentCity,
          tehsil: tehsilName.trim(), serviceCategory: line.service!.category,
          serviceId: line.serviceId, unit: billing.unit === 'quote' ? 'per_job' : billing.unit, date: selectedDate,
          quantity: String(Number(line.quantity))
        });
        const response = await fetch(`/api/rates/quote?${params.toString()}`, {
          headers: { Authorization: `Bearer ${token}` }
        });
        const data = await response.json();
        if (!response.ok || !data.success) {
          return { serviceId: line.serviceId, title: line.service!.title, quantity: Number(line.quantity), unit: billing.unit === 'quote' ? 'per_job' : billing.unit, priced: false, error: data.error || 'Rate not published' };
        }
        return {
          serviceId: line.serviceId, title: line.service!.title, quantity: Number(line.quantity), unit: billing.unit === 'quote' ? 'per_job' : billing.unit,
          priced: true, minimum: data.quote.totalMinimum, maximum: data.quote.totalMaximum,
          materialsIncluded: data.quote.materialsIncluded, source: data.source?.name || 'Published local rate',
          unitRateMinimum: data.quote.rateMinimum, unitRateMaximum: data.quote.rateMaximum,
          baseFee: data.quote.baseFee, minimumCharge: data.quote.minimumCharge,
          appliedAdjustmentPercent: data.quote.appliedAdjustmentPercent
        };
      }));
      const allPriced = results.every(line => line.priced);
      const totalMinimum = results.reduce((sum, line) => sum + (line.priced ? line.minimum : 0), 0);
      const totalMaximum = results.reduce((sum, line) => sum + (line.priced ? line.maximum : 0), 0);
      setRateQuote({ lines: results, allPriced, totalMinimum, totalMaximum });
      setQuoteMessage(allPriced
        ? 'Har item ka approved local rate mil gaya hai. Aap request bhej sakte hain.'
        : 'कुछ चुने हुए कामों का Admin-approved fixed rate उपलब्ध नहीं है। अभी Order नहीं किया जा सकता।');
    } catch {
      setRateQuote(null);
      setQuoteMessage('Abhi rate calculate nahi ho paya. Aap bina rate ke bhi booking request bhej sakte hain; final quote baad mein confirm hoga.');
    } finally {
      setIsLoadingQuote(false);
    }
  };

  const handleConfirm = async () => {
    if (isSubmitting) return;
    if (!selectedPartnerId) { window.alert('पहले अपना Channel Partner चुनें।'); return; }
    if (!currentCity.trim() || !stateName.trim() || !districtName.trim() || basketServices.length === 0 || basketServices.some(line => !Number.isFinite(Number(line.quantity)) || Number(line.quantity) <= 0)) {
      window.alert('Booking ke liye City, State, District aur quantity bharein. Tehsil optional hai.');
      return;
    }
    if (!customerLocation) {
      window.alert('सही Channel Partner खोजने के लिए पहले अपनी वर्तमान GPS लोकेशन साझा करें।');
      captureCustomerLocation();
      return;
    }
    if (!selectedAddress.trim()) {
      window.alert('Booking se pehle map se apna poora service address select karein.');
      setIsEditingAddress(true);
      return;
    }
    setIsSubmitting(true);
    try {
      let bookingId = pendingBookingId;
      if (!bookingId) {
        const result = await submitCustomerBooking({
          serviceId: basketLines[0]?.serviceId || '',
          city: currentCity.trim(),
          scheduledDate: selectedDate,
          scheduledTimeSlot: selectedSlot,
          address: selectedAddress,
          notes,
          paymentMethod,
          serviceArea: { state: stateName.trim(), district: districtName.trim(), tehsil: tehsilName.trim() },
          quantity: Number(basketLines[0]?.quantity || 1),
          lineItems: basketServices.map(line => ({ serviceId: line.serviceId, quantity: Number(line.quantity) })),
          preferredTechnicianUid: selectedPartnerId,
          customerLocation
        });
        if (!result.success || !result.bookingId) {
          window.alert(result.message || 'Booking request save nahi ho payi. Please retry.');
          return;
        }
        bookingId = result.bookingId;
        setPendingBookingId(bookingId);
      }

      const paymentTiming = 'Koi advance payment nahi li gayi. Payment ka option kaam poora hone aur customer ke santusht hone ke baad hi milega.';
      const priceNotice = rateQuote?.allPriced
        ? 'Aapka approved local rate booking mein record hai.'
        : 'Final price Channel Partner ke inspection aur aapki sahmati ke baad confirm hogi.';
      window.alert(`Booking request successfully save ho gayi. Request ID: ${bookingId}. ${priceNotice} ${paymentTiming}`);
      onSuccess(bookingId);
    } catch (error: any) {
      const message = error?.message || 'Booking request save nahi ho payi.';
      window.alert(`${message} Koi advance payment nahi li gayi. ${pendingBookingId ? `Booking ID: ${pendingBookingId}` : ''}`);
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <div className="fixed inset-0 z-50 bg-black/60 backdrop-blur-xs flex items-end sm:items-center justify-center p-0 sm:p-4">
      <div className="w-full max-w-lg bg-white rounded-t-3xl sm:rounded-2xl max-h-[90vh] overflow-y-auto shadow-2xl flex flex-col">
        {/* Header */}
        <div className="sticky top-0 bg-white border-b border-slate-100 px-5 py-3.5 flex items-center justify-between z-10">
          <div>
            <span className="text-xs font-semibold text-blue-600 uppercase tracking-wider">Book Service</span>
            <h2 className="text-base font-bold text-slate-900 leading-tight">काम की बुकिंग</h2>
          </div>
          <button
            onClick={onClose}
            className="w-8 h-8 rounded-full bg-slate-100 hover:bg-slate-200 flex items-center justify-center text-slate-500 transition-colors"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        {/* Content */}
        <div className="p-5 space-y-5">
          {/* Service Guarantee Banner */}
          <div className="bg-blue-50 border border-blue-100 rounded-xl p-3 text-xs text-blue-900">पहले Channel Partner चुनें, फिर उसी की Category में से अपने काम चुनें। हर काम का approved rate दिखेगा।</div>
          <section className="rounded-xl border border-blue-200 p-3 space-y-2">
            <h3 className="text-sm font-bold text-slate-900">1. Channel Partner चुनें</h3>
            <button type="button" onClick={captureCustomerLocation} className="w-full rounded-lg bg-blue-600 px-3 py-2 text-xs font-bold text-white">{customerLocation ? 'GPS लोकेशन दोबारा लें' : 'पहले अपनी GPS लोकेशन साझा करें'}</button>
            <p className="text-[11px] text-slate-600">{locationStatus || 'आपके शहर और 1–15 km service radius में उपलब्ध approved, verified और online partners दिखेंगे।'}</p>
            {isLoadingPartners && <p className="text-xs text-blue-700">Partners खोजे जा रहे हैं…</p>}
            {partnerLoadError && <p role="alert" className="text-xs text-rose-700">{partnerLoadError}</p>}
            {availablePartners.map(partner => <button key={partner.id} type="button" onClick={() => { setSelectedPartnerId(partner.id); setSelectedWorkCategory(''); setBasketLines([]); setRateQuote(null); }} className={'w-full rounded-lg border p-3 text-left ' + (selectedPartnerId === partner.id ? 'border-blue-600 bg-blue-50' : 'border-slate-200 bg-white')}>
              <span className="block text-sm font-bold text-slate-900">{partner.name}</span>
              <span className="block text-[11px] text-slate-600">{partner.city} · {partner.completedJobs || 0} काम पूरे · {partner.rating ? '★ ' + partner.rating.toFixed(1) : 'रेटिंग उपलब्ध नहीं'}</span>
              <span className="block text-[10px] text-blue-700 mt-1">काम की Categories: {(partner.categories || partner.trades).join(', ')}</span>
              {selectedPartnerId === partner.id && <span className="block text-[10px] font-bold text-blue-700 mt-1">चुना गया</span>}
            </button>)}
          </section>
          <div className="grid grid-cols-1 sm:grid-cols-3 gap-2">
            <label className="text-xs font-semibold text-slate-700">State
              <input value={stateName} onChange={e => { setStateName(e.target.value); setRateQuote(null); }} placeholder="e.g. Madhya Pradesh" className="mt-1 w-full rounded-lg border border-slate-300 p-2 text-sm" />
            </label>
            <label className="text-xs font-semibold text-slate-700">District
              <input value={districtName} onChange={e => { setDistrictName(e.target.value); setRateQuote(null); }} placeholder="e.g. Indore" className="mt-1 w-full rounded-lg border border-slate-300 p-2 text-sm" />
            </label>
            <label className="text-xs font-semibold text-slate-700">Tehsil
              <input value={tehsilName} onChange={e => { setTehsilName(e.target.value); setRateQuote(null); }} placeholder="e.g. Rau" className="mt-1 w-full rounded-lg border border-slate-300 p-2 text-sm" />
            </label>
          </div>
          {selectedPartner && <section className="rounded-xl border border-slate-200 p-3 space-y-2">
            <h3 className="text-sm font-bold text-slate-900">2. काम की Category चुनें</h3>
            <div className="flex flex-wrap gap-2">{partnerCategories.map(category => <button key={category} type="button" onClick={() => { setSelectedWorkCategory(category); setBasketLines([]); setRateQuote(null); }} className={'rounded-lg border px-3 py-2 text-xs font-semibold ' + (selectedWorkCategory === category ? 'border-blue-600 bg-blue-600 text-white' : 'border-slate-200 bg-white text-slate-700')}>{category.replace(/_/g, ' ')}</button>)}</div>
            {selectedWorkCategory && <p className="text-[11px] text-slate-600">अब नीचे इसी Category के काम चुनें।</p>}
          </section>}

          {/* Date Selection */}
          <div>
            <label className="text-xs font-bold text-slate-700 uppercase tracking-wider block mb-2 flex items-center gap-1.5">
              <Calendar className="w-3.5 h-3.5 text-blue-600" /> Select Day
            </label>
            <div className="grid grid-cols-3 gap-2">
              {dateOptions.map(day => (
                <button
                  key={day.label}
                  type="button"
                  onClick={() => { setSelectedDate(day.value); setRateQuote(null); }}
                  className={`py-2 px-3 text-xs font-semibold rounded-xl border text-center transition-all ${
                    selectedDate === day.value
                      ? 'bg-blue-600 text-white border-blue-600 shadow-sm'
                      : 'bg-white text-slate-700 border-slate-200 hover:border-blue-300'
                  }`}
                >
                  {day.label}
                </button>
              ))}
            </div>
          </div>

          {/* Time Slot Selection */}
          <div>
            <label className="text-xs font-bold text-slate-700 uppercase tracking-wider block mb-2 flex items-center gap-1.5">
              <Clock className="w-3.5 h-3.5 text-blue-600" /> Preferred Arrival Slot
            </label>
            <div className="space-y-1.5">
              {slotOptions.map(slot => (
                <button
                  key={slot}
                  type="button"
                  onClick={() => setSelectedSlot(slot)}
                  className={`w-full text-left px-3.5 py-2.5 text-xs font-medium rounded-xl border transition-all flex items-center justify-between ${
                    selectedSlot === slot
                      ? 'bg-blue-50/80 text-blue-900 border-blue-500 font-semibold'
                      : 'bg-white text-slate-700 border-slate-200 hover:border-slate-300'
                  }`}
                >
                  <span>{slot}</span>
                  {selectedSlot === slot && <CheckCircle2 className="w-4 h-4 text-blue-600 shrink-0" />}
                </button>
              ))}
            </div>
          </div>

          {/* Service Location with Google Places Autocomplete */}
          <div>
            <div className="flex items-center justify-between mb-2">
              <label className="text-xs font-bold text-slate-700 uppercase tracking-wider flex items-center gap-1.5">
                <MapPin className="w-3.5 h-3.5 text-blue-600" /> Service Location ({currentCity})
              </label>
              <button
                type="button"
                onClick={() => {
                if (isEditingAddress && savedCityAddress) setSelectedAddress(savedCityAddress);
                setIsEditingAddress(!isEditingAddress);
              }}
                className="text-xs text-blue-600 hover:text-blue-700 font-medium"
              >
                {isEditingAddress ? 'Use Saved' : '+ Search on Map'}
              </button>
            </div>

            {isEditingAddress ? (
              <div className="space-y-1">
                <PlaceAutocompleteInput
                  initialValue={customAddress || selectedAddress}
                  cityBias={currentCity}
                  placeholder={`Search locality, building, colony in ${currentCity}...`}
                  onAddressSelect={(addr) => {
                    setCustomAddress(addr);
                    setSelectedAddress(addr);
                    setCustomerLocation(null);
                    setLocationStatus('Service address changed. Please capture GPS again so the partner is matched to the correct place.');
                  }}
                />
                <span className="text-[10px] text-slate-400 block px-1">
                  Powered by Google Places API · Tap mic to speak address
                </span>
              </div>
            ) : (
              <div className="p-3 bg-slate-50 border border-slate-200 rounded-xl text-xs text-slate-800 leading-relaxed flex items-start gap-2">
                <MapPin className="w-4 h-4 text-slate-400 shrink-0 mt-0.5" />
                <span>{selectedAddress}</span>
              </div>
            )}
          </div>
          <div className="mt-2 rounded-xl border border-blue-100 bg-blue-50 p-3 space-y-2">
            <button type="button" onClick={captureCustomerLocation}
              className="w-full rounded-lg bg-blue-600 px-3 py-2 text-xs font-bold text-white">
              <MapPin className="inline w-3.5 h-3.5 mr-1" /> Use my current GPS location
            </button>
            <p className="text-[11px] text-blue-900">{locationStatus || (customerLocation ? 'GPS location saved for this booking.' : 'GPS is used only to match nearby Channel Partners within the service radius.')}</p>
          </div>


          <div className="rounded-xl border border-slate-200 p-3 space-y-3">
            <div className="flex items-center justify-between">
              <h3 className="text-sm font-bold text-slate-900">3. अपने काम चुनें</h3>
              <span className="text-xs text-slate-500">{basketLines.length}/20</span>
            </div>
            {basketServices.map((line, index) => (
              <div key={line.serviceId + '-' + index} className="grid grid-cols-[1fr_92px_32px] gap-2 items-end">
                <div className="min-w-0">
                  <p className="text-xs font-semibold text-slate-700 truncate">{line.service?.title}</p>
                  <p className="text-[10px] text-slate-500">{getBillingProfile(line.service!).quantityPrompt}</p>
                </div>
                <label className="text-[10px] text-slate-600">Quantity
                  <input type="number" min="0.01" step="0.01" value={line.quantity} onChange={e => updateBasketQuantity(index, e.target.value)} className="mt-1 w-full rounded-lg border border-slate-300 p-2 text-sm" />
                </label>
                <button type="button" aria-label="Remove work item" onClick={() => removeBasketLine(index)} disabled={basketLines.length === 1} className="h-9 rounded-lg border border-slate-200 text-slate-500 disabled:opacity-30">×</button>
              </div>
            ))}
            <div className="flex gap-2">
              <select value={additionalServiceId} onChange={e => setAdditionalServiceId(e.target.value)} className="min-w-0 flex-1 rounded-lg border border-slate-300 p-2 text-xs">
                <option value="">काम चुनें…</option>
                {categoryServices.filter(item => !basketLines.some(line => line.serviceId === item.id)).map(item => { const rate = serviceRateMap[item.id]; const rateText = !stateName.trim() || !districtName.trim() ? 'रेट देखने के लिए State और District भरें' : rate ? `₹${rate.minimum}${rate.maximum !== rate.minimum ? '–₹' + rate.maximum : ''}/${rate.unit}` : 'मंजूर रेट उपलब्ध नहीं'; return <option key={item.id} value={item.id}>{item.title} — {rateText}</option>; })}
              </select>
              <button type="button" onClick={addBasketLine} disabled={!selectedPartner || !selectedWorkCategory || !additionalServiceId || basketLines.length >= 20} className="rounded-lg bg-blue-600 px-3 py-2 text-xs font-semibold text-white disabled:opacity-40">+ Add</button>
            </div>
            <p className="text-xs text-slate-600">हर चुने हुए काम का रेट और कुल राशि नीचे जाँचकर दिखाई जाएगी।</p>
            {quoteMessage && <p className="text-xs text-slate-600">{quoteMessage}</p>}
          </div>

          {/* Problem Notes with Gemini 3.5 Transcribe Voice Input */}
          <div>
            <div className="flex items-center justify-between mb-1.5">
              <label className="text-xs font-bold text-slate-700 uppercase tracking-wider">
                Describe Issue (Voice or Text)
              </label>
              <button
                type="button"
                onClick={isRecordingNote ? stopNoteRecording : startNoteRecording}
                disabled={isTranscribingNote}
                className={`flex items-center gap-1 text-[11px] font-semibold px-2 py-0.5 rounded-lg transition-colors ${
                  isRecordingNote
                    ? 'bg-rose-500 text-white animate-pulse'
                    : isTranscribingNote
                    ? 'bg-amber-100 text-amber-700'
                    : 'bg-blue-50 text-blue-700 hover:bg-blue-100'
                }`}
              >
                {isTranscribingNote ? (
                  <>
                    <Loader2 className="w-3 h-3 animate-spin" />
                    <span>Transcribing audio...</span>
                  </>
                ) : isRecordingNote ? (
                  <>
                    <MicOff className="w-3 h-3" />
                    <span>Stop & Transcribe</span>
                  </>
                ) : (
                  <>
                    <Mic className="w-3 h-3 text-blue-600" />
                    <span>Speak Issue</span>
                  </>
                )}
              </button>
            </div>

            <div className="relative">
              <input
                type="text"
                value={notes}
                onChange={e => setNotes(e.target.value)}
                placeholder="e.g. Fan making clicking sound, AC gas refill needed, tap leaking"
                className="w-full text-xs p-3 rounded-xl border border-slate-300 focus:outline-none focus:ring-2 focus:ring-blue-500"
              />
            </div>
          </div>

          {/* Payment Method Selector */}
          <div>
            <label className="text-xs font-bold text-slate-700 uppercase tracking-wider block mb-2 flex items-center gap-1.5">
              <IndianRupee className="w-3.5 h-3.5 text-blue-600" /> Payment After Service
            </label>
            <div className="grid grid-cols-2 gap-2">
              {([
                { value: 'upi' as const, title: 'UPI', detail: 'Kaam poora hone ke baad' },
                { value: 'card' as const, title: 'Debit / Credit Card', detail: 'Kaam poora hone ke baad' },
                { value: 'netbanking' as const, title: 'Net Banking', detail: 'Kaam poora hone ke baad' },
                { value: 'cash' as const, title: 'Cash After Service', detail: 'Kaam poora hone ke baad' }
              ]).map(option => (
                <button
                  key={option.value}
                  type="button"
                  onClick={() => setPaymentMethod(option.value)}
                  className={`p-3 rounded-xl border text-left transition-all disabled:opacity-40 disabled:cursor-not-allowed ${
                    paymentMethod === option.value
                      ? 'border-blue-600 bg-blue-50/70 text-blue-900 font-semibold shadow-xs'
                      : 'border-slate-200 hover:border-slate-300 bg-white'
                  }`}
                >
                  <div className="text-xs font-bold">{option.title}</div>
                  <p className="text-[11px] text-slate-500 mt-0.5 font-normal">{option.detail}</p>
                </button>
              ))}
            </div>

            <div className="p-3 bg-blue-50 border border-blue-200 rounded-xl flex items-start gap-2.5">
              <Shield className="w-4 h-4 text-blue-700 shrink-0 mt-0.5" />
              <p className="text-[10px] text-blue-900 leading-relaxed">
                Booking ke samay koi advance, reserve ya online payment nahi li jayegi. Aapka chuna hua payment option sirf preference hai. Kaam poora hone aur aapki sahmati ke baad hi payment li jayegi; online payment ko server verify karega.
              </p>
            </div>
          </div>

          {/* Server-approved local quote; no mock starting price is presented as payable. */}
          <div className="bg-slate-50 rounded-xl p-4 border border-slate-200 space-y-2">
            <div className="text-xs font-bold text-slate-800 uppercase tracking-wider">Local Price Estimate</div>
            <div className="text-[11px] text-slate-600">Billing basis: {billingProfile.label} ({billingProfile.hindiLabel}) · {billingProfile.note}</div>
            <button type="button" onClick={fetchRateQuote} disabled={isLoadingQuote} className="w-full rounded-lg bg-blue-600 px-3 py-2 text-xs font-semibold text-white disabled:opacity-50">
              {isLoadingQuote ? 'Calculating total…' : 'Calculate item-wise total'}
            </button>
            {quoteMessage && <p className="text-[11px] text-slate-600" role="status">{quoteMessage}</p>}
            {rateQuote ? (
              <>
                {rateQuote.lines.map((line: any) => (
                  <div key={line.serviceId} className="flex items-start justify-between gap-3 border-t border-slate-200 pt-2 text-xs">
                    <div><strong>{line.title}</strong><div className="text-[10px] text-slate-500">Qty {line.quantity} · {line.unit}</div>
                      {line.priced && <div className="text-[10px] text-slate-500">Rate ₹{line.unitRateMinimum}{line.unitRateMaximum !== line.unitRateMinimum ? '–₹' + line.unitRateMaximum : ''}/{line.unit}{line.baseFee > 0 ? ` · Base fee ₹${line.baseFee}` : ''}{line.minimumCharge > 0 ? ` · Minimum charge ₹${line.minimumCharge}` : ''}</div>}
                      {line.priced && line.appliedAdjustmentPercent !== 0 && <div className="text-[10px] font-semibold text-emerald-700">Admin rate {line.appliedAdjustmentPercent > 0 ? 'increase' : 'decrease'}: {Math.abs(line.appliedAdjustmentPercent)}%</div>}
                      {line.priced && <div className="text-[10px] font-semibold text-amber-800">Materials are not included. Customer must supply all required materials.</div>}
                      {!line.priced && <div className="text-[10px] font-semibold text-amber-700">Final price Partner ke inspection ke baad aapki sahmati se tay hoga.</div>}
                    </div>
                    <strong className="shrink-0">{line.priced ? `₹${line.minimum}${line.maximum !== line.minimum ? ' – ₹' + line.maximum : ''}` : 'Rate unavailable'}</strong>
                  </div>
                ))}
                <div className="flex justify-between border-t border-slate-300 pt-2 text-sm font-bold">
                  <span>{rateQuote.allPriced ? 'Estimated total' : 'Priced items subtotal'}</span>
                  <strong>₹{rateQuote.totalMinimum}{rateQuote.totalMaximum !== rateQuote.totalMinimum ? ' – ₹' + rateQuote.totalMaximum : ''}</strong>
                </div>
                <div className="text-[10px] text-slate-600">{rateQuote.allPriced ? 'Rates are from approved local rate cards. Materials are not included unless explicitly shown.' : 'No fixed rate is being assumed. Partner will share the work estimate and customer approval is required before extra work or payment.'} Extra work outside the selected service scope requires the customer's approval.</div>
                  </>
            ) : (
              <div className="rounded-lg bg-amber-50 border border-amber-200 p-3 text-xs text-amber-900">
                पहले State और District भरें। हर काम का Admin-approved rate जाँचने के बाद ही Order बटन सक्रिय होगा। जिस काम का मंजूर रेट नहीं है, उसे अभी बुक नहीं किया जा सकता।
              </div>
            )}
          </div>
        </div>

        {/* Sticky Action Footer */}
        <div className="sticky bottom-0 bg-white border-t border-slate-200 p-4 flex items-center justify-between gap-4">
          <div>
            <span className="text-[11px] text-slate-500 block">Final Amount</span>
            <span className="text-sm font-extrabold text-blue-700">{totalAmount === null ? 'Partner quote pending' : `₹${totalAmount}${quoteMaximum !== basePrice ? ` – ₹${quoteMaximum}` : ''}`}</span>
          </div>

          {rateQuote?.allPriced && selectedPartnerId && basketLines.length > 0 && (
            <button
              type="button"
              onClick={handleConfirm}
              disabled={isSubmitting}
              className="flex-1 bg-blue-600 hover:bg-blue-700 text-white font-semibold py-3 px-4 rounded-xl text-xs flex items-center justify-center gap-2 shadow-md shadow-blue-600/20 active:scale-[0.98] transition-all disabled:opacity-50"
            >
              {isSubmitting ? <><Loader2 className="w-4 h-4 animate-spin" /> Processing...</> : <span>Order बुक करें</span>}
            </button>
          )}
        </div>
      </div>
    </div>
  );
};
