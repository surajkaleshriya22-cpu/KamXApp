import React, { useEffect, useState } from 'react';
import { toKamXAppDisplayId } from '../../utils/quickFixId';
import {
  Zap,
  Wrench,
  Search,
  MapPin,
  Star,
  ShieldCheck,
  Clock,
  ArrowRight,
  Sparkles,
  ChevronRight,
  UserCheck,
  CheckCircle2,
  Navigation,
  Shield,
  KeyRound,
  Briefcase,
  CalendarCheck,
  Wind,
  Snowflake,
  X,
  Compass,
  Music,
  Copy
} from 'lucide-react';
import { useQuickFix } from '../../context/QuickFixContext';
import { Booking, ServiceItem, ServiceCategoryType } from '../../types';
import { auth, isFirebaseConfigured } from '../../lib/firebase';
import { ServiceBookingSheet } from './ServiceBookingSheet';
import { LiveTrackingSheet } from './LiveTrackingSheet';
import { ReviewModal } from './ReviewModal';
import { BookingSosButton } from '../shared/BookingSosButton';
import { CustomerAuthModal } from './CustomerAuthModal';
import { NearbyStoresModal } from './NearbyStoresModal';
import { INDIAN_CITIES } from '../../data/mockData';
import { CustomerComplaintPanel } from './CustomerComplaintPanel';

export const CustomerHome: React.FC = () => {
  const {
    language,
    services,
    selectedCategory,
    setSelectedCategory,
    currentCity,
    setCurrentCity,
    customer,
    currentUser,
    isAuthenticated,
    setShowAuthModal,
    setShowProfileDrawer,
    bookings,
    activeBookingId,
    setActiveBookingId,
    setActiveRole
  } = useQuickFix();

  const [searchQuery, setSearchQuery] = useState('');
  const [selectedServiceToBook, setSelectedServiceToBook] = useState<ServiceItem | null>(null);
  const [showLiveTracking, setShowLiveTracking] = useState(false);
  const [showReviewModal, setShowReviewModal] = useState(false);
  const [showBookingsList, setShowBookingsList] = useState(false);
  const [showNearbyStores, setShowNearbyStores] = useState(false);
  const [serverBookings, setServerBookings] = useState<Booking[]>([]);
  const [serverBookingsLoaded, setServerBookingsLoaded] = useState(false);
  const [bookingFeedError, setBookingFeedError] = useState('');

  // Load the signed-in customer's own bookings and private start OTP from the server.
  useEffect(() => {
    let cancelled = false;
    const loadCustomerBookings = async () => {
      const firebaseUser = auth.currentUser;
      if (!isFirebaseConfigured || !firebaseUser || currentUser?.role !== 'customer' || currentUser.uid !== firebaseUser.uid) {
        setServerBookings([]);
        setServerBookingsLoaded(false);
        setBookingFeedError('');
        return;
      }
      try {
        const token = await firebaseUser.getIdToken();
        const response = await fetch('/api/customer/bookings', { headers: { Authorization: 'Bearer ' + token } });
        const result = await response.json();
        if (!response.ok || !result.success || !Array.isArray(result.bookings)) throw new Error(result.error || 'Bookings could not be loaded.');
        if (cancelled) return;
        const mapped: Booking[] = (result.bookings as unknown[]).map((item: any): Booking => ({
          id: String(item.id || ''),
          serviceId: String(item.serviceId || ''),
          serviceTitle: String(item.serviceTitle || 'KamXApp Service'),
          category: item.category as ServiceCategoryType,
          customerName: String(item.customerName || currentUser.displayName || ''),
          customerPhone: String(item.customerPhone || currentUser.phoneNumber || ''),
          customerAddress: String(item.customerAddress || ''),
          city: String(item.city || currentUser.city || currentCity),
          pincode: String(item.pincode || currentUser.pincode || ''),
          scheduledDate: String(item.scheduledDate || ''),
          scheduledTimeSlot: String(item.scheduledTimeSlot || ''),
          notes: String(item.notes || ''),
          lineItems: Array.isArray(item.lineItems) ? item.lineItems : [],
          quoteRange: item.quoteRange && typeof item.quoteRange === 'object' ? item.quoteRange : undefined,
          status: item.status as Booking['status'],
          technicianName: String(item.technicianName || ''),
          technicianPhone: String(item.technicianPhone || ''),
          startOtp: '',
          price: Number(item.price || 0),
          visitingCharges: Number(item.visitingCharges || 0),
          discount: Number(item.discount || 0),
          taxes: Number(item.taxes || 0),
          totalAmount: Number(item.totalAmount || 0),
          // Partner commission and payout fields are intentionally never sent to customers.
          commissionRate: 0, adminCommission: 0, technicianPayout: 0,
          paymentMethod: String(item.paymentMethod || 'unknown') as Booking['paymentMethod'],
          paymentStatus: String(item.paymentStatus || 'pending') as Booking['paymentStatus'],
          acceptedAt: String(item.acceptedAt || ''),
          serviceDeadline: String(item.serviceDeadline || ''),
          createdAt: String(item.createdAt || '')
        }));
        const active = mapped.find((booking) => booking.id === activeBookingId) || mapped.find((booking) => !['completed', 'cancelled'].includes(booking.status)) || mapped[0];
        if (active && ['assigned', 'technician_en_route'].includes(active.status)) {
          try {
            const otpResponse = await fetch('/api/customer/bookings/' + encodeURIComponent(active.id) + '/start-otp', { headers: { Authorization: 'Bearer ' + token } });
            const otpResult = await otpResponse.json();
            if (otpResponse.ok && otpResult.success && /^\d{6}$/.test(String(otpResult.startOtp || ''))) active.startOtp = String(otpResult.startOtp);
          } catch { /* Never expose a locally stored OTP when secure retrieval fails. */ }
        }
        setServerBookings(mapped);
        setServerBookingsLoaded(true);
        setBookingFeedError('');
      } catch (error) {
        if (!cancelled) {
          setServerBookings([]);
          setServerBookingsLoaded(true);
          setBookingFeedError(error instanceof Error ? error.message : 'Bookings could not be loaded.');
        }
      }
    };
    void loadCustomerBookings();
    const refreshTimer = window.setInterval(() => { void loadCustomerBookings(); }, 20000);
    return () => { cancelled = true; window.clearInterval(refreshTimer); };
  }, [currentUser?.uid, currentUser?.role, currentCity, bookings.length, activeBookingId]);


  const customerBookings = serverBookingsLoaded ? serverBookings : bookings;
  const activeBooking = customerBookings.find(b => b.id === activeBookingId) || customerBookings.find(b => b.status !== 'completed' && b.status !== 'cancelled') || customerBookings[0];

  const filteredServices = services.filter(service => {
    const matchesCat = selectedCategory === 'all' || service.category === selectedCategory || (selectedCategory === 'technician' && (service.category === 'ac_repair' || service.category === 'fridge_repair' || service.category === 'appliance_repair'));
    const matchesQuery =
      service.title.toLowerCase().includes(searchQuery.toLowerCase()) ||
      service.description.toLowerCase().includes(searchQuery.toLowerCase()) ||
      (service.hindiTitle && service.hindiTitle.includes(searchQuery));
    return matchesCat && matchesQuery;
  });

  return (
    <div className="flex-1 flex flex-col min-h-0 relative">
      {/* Top Bar */}
      <header className="sticky top-0 bg-white/95 backdrop-blur-md border-b border-orange-100 px-4 py-2.5 z-20">
        <div className="flex items-center justify-center pb-2 mb-2 border-b border-orange-100">
          <img src="/brand/kamxapp-logo.svg" alt="KamXApp — हर काम का एक समाधान" className="h-12 w-auto max-w-[250px] object-contain" />
        </div>
        <div className="flex items-center justify-between gap-3 mb-2.5">
          {/* City Selector */}
          <div className="flex items-center gap-1.5 text-xs text-slate-700">
            <div className="w-7 h-7 rounded-full bg-blue-100 flex items-center justify-center text-blue-700">
              <MapPin className="w-3.5 h-3.5" />
            </div>
            <div>
              <div className="text-[10px] text-slate-400 font-semibold uppercase tracking-wider">{language === 'hi' ? 'आपका शहर' : 'Your City'}</div>
              <select
                value={currentCity}
                onChange={e => setCurrentCity(e.target.value)}
                className="font-bold text-slate-900 bg-transparent cursor-pointer focus:outline-none"
              >
                <option value="" disabled>{language === 'hi' ? 'शहर चुनें' : 'Select city'}</option>
                {INDIAN_CITIES.map(c => (
                  <option key={c} value={c}>{c}</option>
                ))}
              </select>
            </div>
          </div>

          {/* User Account Button */}
          <button
            onClick={() => {
              if (isAuthenticated) {
                setShowProfileDrawer(true);
              } else {
                setShowAuthModal(true);
              }
            }}
            className="flex items-center gap-2 py-1 px-2.5 rounded-full bg-slate-100 hover:bg-slate-200 border border-slate-200 text-xs font-semibold text-slate-800 transition-colors"
          >
            <div className="w-5 h-5 rounded-full bg-blue-600 text-white text-[10px] flex items-center justify-center font-bold">
              {(currentUser?.displayName || customer.name).charAt(0)}
            </div>
            <span className="hidden xs:inline max-w-[80px] truncate">
              {(currentUser?.displayName || customer.name).split(' ')[0]}
            </span>
          </button>
        </div>

        {/* Search Input */}
        <div className="relative">
          <Search className="w-4 h-4 text-slate-400 absolute left-3 top-2.5" />
          <input
            type="text"
            value={searchQuery}
            onChange={e => setSearchQuery(e.target.value)}
            placeholder={language === 'hi' ? 'AC गैस, फ्रिज, पंखा, नल की सेवा खोजें...' : 'Search AC gas refill, fridge cooling, fan, tap...'}
            className="w-full text-xs pl-9 pr-4 py-2 rounded-xl bg-slate-100 border border-slate-200 focus:outline-none focus:bg-white focus:ring-2 focus:ring-blue-500 transition-all placeholder:text-slate-400"
          />
        </div>
      </header>

      {/* Main Content Scroll Area */}
      <div className="flex-1 overflow-y-auto p-4 space-y-4">
        {isAuthenticated && currentUser?.role === 'customer' && currentUser.quickFixId && (
          <div className="rounded-xl border border-blue-200 bg-blue-50 p-3 flex items-center justify-between gap-3">
            <div className="min-w-0">
              <p className="text-[10px] font-semibold text-blue-700">{language === 'hi' ? 'आपकी स्थायी KamXApp ID' : 'Your permanent KamXApp ID'}</p>
              <p className="font-mono text-sm font-extrabold tracking-wide text-blue-950">{toKamXAppDisplayId(currentUser.quickFixId)}</p>
              <p className="text-[10px] text-blue-700">{language === 'hi' ? 'Customer Care से मदद लेते समय यह ID बताएं।' : 'Share this ID with Customer Care when you need help.'}</p>
            </div>
            <button type="button" onClick={() => { void navigator.clipboard?.writeText(toKamXAppDisplayId(currentUser.quickFixId)); }}
              className="shrink-0 rounded-lg bg-blue-600 px-3 py-2 text-[10px] font-bold text-white inline-flex items-center gap-1">
              <Copy className="w-3 h-3" /> {language === 'hi' ? 'कॉपी' : 'Copy ID'}
            </button>
          </div>
        )}
        {/* Active Booking Banner (if exists and not completed) */}
        {activeBooking && activeBooking.status !== 'completed' && activeBooking.status !== 'cancelled' && (
          <div
            onClick={() => setShowLiveTracking(true)}
            className="bg-blue-900 text-white rounded-2xl p-3.5 shadow-md border border-blue-800 cursor-pointer hover:bg-blue-950 transition-all flex items-center justify-between"
          >
            <div className="flex items-center gap-3">
              <div className="w-10 h-10 rounded-xl bg-blue-700/80 flex items-center justify-center text-white shrink-0">
                <Navigation className="w-5 h-5 text-blue-300 animate-pulse" />
              </div>
              <div>
                <div className="flex items-center gap-2">
                  <span className="text-[10px] font-bold text-blue-300 uppercase tracking-wider">
                    {activeBooking.status.replace(/_/g, ' ')}
                  </span>
                  {serverBookingsLoaded && activeBooking.startOtp && <span className="text-[10px] bg-blue-800 text-blue-200 px-1.5 py-0.2 rounded font-mono">OTP: {activeBooking.startOtp}</span>}
                </div>
                <h4 className="text-xs font-bold truncate max-w-[190px]">{activeBooking.serviceTitle}</h4>
                <p className="text-[11px] text-blue-200">{activeBooking.technicianName} is on the way</p>
                {activeBooking.lineItems?.length ? (
                  <div className="mt-1 space-y-0.5 max-w-[220px]">
                    {activeBooking.lineItems.map((line, index) => (
                      <p key={line.serviceId + '-' + index} className="text-[10px] text-blue-100 truncate">
                        {line.serviceTitle} × {line.quantity} · {line.pricingStatus === 'priced_from_published_rate'
                          ? `₹${line.lineTotalMinimum}${line.lineTotalMaximum !== line.lineTotalMinimum ? '–₹' + line.lineTotalMaximum : ''}`
                          : 'Final quote after inspection'}
                      </p>
                    ))}
                    <p className="text-[10px] font-bold text-white">
                      {activeBooking.lineItems.every(line => line.pricingStatus === 'priced_from_published_rate')
                        ? `Item total: ₹${activeBooking.lineItems.reduce((sum, line) => sum + line.lineTotalMinimum, 0)}`
                        : 'Some item rates need inspection'}
                    </p>
                  </div>
                ) : null}
              </div>
            </div>
            <div className="flex items-center gap-1 text-xs font-bold text-blue-300 shrink-0">
              <span>{language === 'hi' ? 'ट्रैक करें' : 'Track'}</span>
              <ChevronRight className="w-4 h-4" />
            </div>
          </div>
        )}

        {activeBooking && ['assigned', 'technician_en_route', 'in_progress'].includes(activeBooking.status) && (
          <BookingSosButton bookingId={activeBooking.id} reporterRole="customer" />
        )}

        {/* Hero Promo Banner */}
        <div className="relative overflow-hidden rounded-2xl bg-gradient-to-r from-blue-700 via-blue-600 to-indigo-700 text-white p-4.5 shadow-md">
          <div className="relative z-10 space-y-2">
            <div className="inline-flex items-center gap-1.5 bg-white/20 backdrop-blur-sm px-2.5 py-0.5 rounded-full text-[10px] font-bold tracking-wide">
              <Sparkles className="w-3 h-3 text-amber-300" />
              <span>{language === 'hi' ? 'भारत की भरोसेमंद घरेलू सेवाएँ' : 'India’s Most Trusted Home Services'}</span>
            </div>
            <h1 className="text-base font-extrabold tracking-tight leading-snug">
              {language === 'hi' ? 'प्रमाणित इलेक्ट्रीशियन, प्लंबर और AC/फ्रिज तकनीशियन' : 'Certified Electricians, Plumbers & AC/Fridge Technicians'}
            </h1>
            <p className="text-xs text-blue-100 max-w-xs">
              {language === 'hi' ? 'बुकिंग से पहले स्पष्ट रेट, पहचान सत्यापन और सेवा वारंटी की जानकारी' : 'Transparent upfront rate cards, verified ID checks, service guarantee & warranty information.'}
            </p>
          </div>
        </div>

        {/* Real-World Places & Spare Parts Stores Locator Banner */}
        <div className="bg-gradient-to-r from-slate-900 to-indigo-950 text-white rounded-2xl p-3.5 shadow-sm border border-slate-800 flex items-center justify-between">
          <div className="flex items-center gap-3">
            <div className="w-10 h-10 rounded-xl bg-blue-600/30 border border-blue-500/40 flex items-center justify-center text-blue-300 shrink-0">
              <Compass className="w-5 h-5 text-amber-400" />
            </div>
            <div>
              <div className="flex items-center gap-1 text-[10px] text-amber-400 font-bold uppercase tracking-wider">
                <Sparkles className="w-3 h-3" />
                <span>{language === 'hi' ? 'Google Maps से जुड़ा' : 'Google Maps Grounded'}</span>
              </div>
              <h3 className="text-xs font-bold text-white">{language === 'hi' ? 'हार्डवेयर और स्पेयर पार्ट्स की दुकानें' : 'Hardware & Spare Parts Stores'}</h3>
              <p className="text-[11px] text-slate-300">Locate real electrical & plumbing supply shops in {currentCity}</p>
            </div>
          </div>
          <button
            type="button"
            onClick={() => setShowNearbyStores(true)}
            className="px-3 py-1.5 bg-blue-600 hover:bg-blue-500 text-white text-xs font-semibold rounded-xl shrink-0 transition-colors shadow-xs"
          >
            {language === 'hi' ? 'जगह खोजें' : 'Find Places'}
          </button>
        </div>

        {/* All KamXApp partner categories */}
        <div>
          <div className="flex items-center justify-between mb-2">
            <h2 className="text-xs font-bold text-slate-800 uppercase tracking-wider">{language === 'hi' ? 'पार्टनर की श्रेणी चुनें' : 'Choose a Partner Category'}</h2>
            <span className="text-[11px] text-slate-500">{filteredServices.length} services</span>
          </div>
          <div className="grid grid-cols-2 sm:grid-cols-4 gap-2">
            {([
              ['electrician','Electrician','बिजली मिस्त्री'],
              ['plumber','Plumber','प्लंबर'],
              ['ac_repair','AC Repair','एसी मरम्मत'],
              ['fridge_repair','Fridge Repair','फ्रिज मरम्मत'],
              ['appliance_repair','Appliance Repair','घरेलू उपकरण मरम्मत'],
              ['welder','Welder / Fabricator','वेल्डर'],
              ['mechanic','Mechanic','मैकेनिक'],
              ['driver','Driver','ड्राइवर'],
              ['tourist_guide','Tourist Guide','टूरिस्ट गाइड'],
              ['contractor','Contractor','ठेकेदार'],
              ['bike_taxi','Bike Taxi Captain','बाइक टैक्सी'],
              ['kaamkaaj_partner','Kaam-Kaaj / Home Help','सफाई, खाना, कपड़े और घरेलू सहायता'],
              ['carpenter','Carpenter','बढ़ई'],
              ['painter','Painter','पेंटर'],
              ['gardener','Gardener','माली'],
              ['pest_control','Pest Control','कीट नियंत्रण'],
              ['house_shifting','House Shifting','घर शिफ्टिंग'],
              ['car_wash','Car Washing','कार वॉश'],
              ['transport','Transport & Delivery','सामान ढुलाई और डिलीवरी']
            ] as const).map(([id,label,hindi]) => (
              <button
                key={id}
                type="button"
                onClick={() => setSelectedCategory(id)}
                className={`min-h-[58px] p-2 rounded-xl border text-left transition-all ${selectedCategory === id ? 'bg-blue-600 text-white border-blue-600 shadow-sm' : 'bg-white text-slate-800 border-slate-200 hover:border-blue-300'}`}
              >
                <span className="block text-xs font-bold leading-tight">{label}</span>
                <span className={`block text-[10px] mt-1 ${selectedCategory === id ? 'text-blue-100' : 'text-slate-500'}`}>{hindi}</span>
              </button>
            ))}
          </div>
        </div>

        {/* Services List */}
        <div className="space-y-3">
          {filteredServices.map(service => (
            <div
              key={service.id}
              className="bg-white border border-slate-200 rounded-2xl p-4 shadow-xs hover:border-blue-300 hover:shadow-md transition-all space-y-3"
            >
              {/* Card Header */}
              <div className="flex items-start justify-between gap-2">
                <div className="space-y-0.5">
                  <div className="flex items-center gap-2">
                    <span className={`inline-flex items-center gap-1 px-2 py-0.5 rounded text-[10px] font-bold uppercase ${
                      service.category === 'electrician'
                        ? 'bg-amber-100 text-amber-800'
                        : 'bg-cyan-100 text-cyan-800'
                    }`}>
                      {service.category === 'electrician' ? <Zap className="w-3 h-3 fill-current" /> : <Wrench className="w-3 h-3" />}
                      <span>{service.category}</span>
                    </span>
                    {service.badge && (
                      <span className="text-[10px] text-blue-600 font-semibold bg-blue-50 px-2 py-0.5 rounded">
                        {service.badge}
                      </span>
                    )}
                  </div>
                  <h3 className="text-sm font-bold text-slate-900 leading-snug">{service.title}</h3>
                  {service.hindiTitle && (
                    <p className="text-[11px] text-slate-400 font-medium">{service.hindiTitle}</p>
                  )}
                </div>

                <div className="text-right shrink-0">
                  <div className="text-[10px] text-slate-400 uppercase font-semibold">{language === 'hi' ? 'स्थानीय सेवा दर' : 'Local item rate'}</div>
                  <div className="text-sm font-extrabold text-blue-700">{language === 'hi' ? 'स्वीकृत स्थानीय दर' : 'Approved local rate'}</div>
                  <div className="text-[9px] text-slate-500">{language === 'hi' ? 'इलाका चुनने पर बुकिंग से पहले पक्का रेट दिखेगा' : 'Select your area to see the confirmed rate before booking'}</div>
                </div>
              </div>

              {/* Description */}
              <p className="text-xs text-slate-600 leading-relaxed">{service.description}</p>

              {/* What's included preview */}
              <div className="bg-slate-50 rounded-xl p-2.5 border border-slate-100 space-y-1">
                <div className="text-[10px] font-bold text-slate-500 uppercase tracking-wider">{language === 'hi' ? 'सेवा में शामिल:' : 'Service Scope:'}</div>
                {service.included.slice(0, 2).map((inc, i) => (
                  <div key={i} className="flex items-center gap-1.5 text-[11px] text-slate-700">
                    <CheckCircle2 className="w-3 h-3 text-emerald-600 shrink-0" />
                    <span>{inc}</span>
                  </div>
                ))}
              </div>

              {/* Meta & Book Action */}
              <div className="flex items-center justify-between pt-1 border-t border-slate-100 text-xs">
                <div className="flex items-center gap-2 text-slate-500">
                  <div className="flex items-center text-amber-500 font-semibold gap-0.5">
                    <Star className="w-3.5 h-3.5 fill-current" />
                    <span>{service.rating}</span>
                  </div>
                  <span>·</span>
                  <span className="flex items-center gap-1">
                    <Clock className="w-3 h-3" />
                    <span>{service.durationMinutes}m</span>
                  </span>
                </div>

                <button
                  type="button"
                  onClick={() => setSelectedServiceToBook(service)}
                  className="bg-blue-600 hover:bg-blue-700 text-white font-bold py-1.5 px-4 rounded-xl text-xs flex items-center gap-1 shadow-xs active:scale-95 transition-all"
                >
                  <span>Book Now</span>
                  <ArrowRight className="w-3.5 h-3.5" />
                </button>
              </div>
            </div>
          ))}
        </div>

        {/* Quick Access to Admin Console and Partner App */}
        <div className="bg-gradient-to-r from-slate-900 to-blue-950 text-white rounded-2xl p-4 border border-slate-800 shadow-md space-y-3">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-2">
              <div className="w-8 h-8 rounded-xl bg-blue-600/30 text-blue-400 border border-blue-500/40 flex items-center justify-center">
                <Shield className="w-4 h-4" />
              </div>
              <div>
                <h4 className="text-xs font-bold text-white">KamXApp Admin HQ & Operations</h4>
                <p className="text-[10px] text-slate-400">Customer, Booking Dispatch, KYC & Payment Console</p>
              </div>
            </div>
            <span className="text-[9px] bg-blue-900 text-blue-300 font-mono px-2 py-0.5 rounded-full border border-blue-700">
              Passcode: ADMIN2026
            </span>
          </div>

          <div className="grid grid-cols-2 gap-2 text-xs">
            <button
              type="button"
              onClick={() => setActiveRole('admin')}
              className="py-2 px-3 rounded-xl bg-blue-600 hover:bg-blue-500 active:scale-95 text-white font-bold flex items-center justify-center gap-1.5 shadow-md shadow-blue-600/20 transition-all text-[11px]"
            >
              <KeyRound className="w-3.5 h-3.5 text-blue-200" />
              <span>Admin Login / Dashboard</span>
            </button>
            <button
              type="button"
              onClick={() => setActiveRole('technician')}
              className="py-2 px-3 rounded-xl bg-slate-800 hover:bg-slate-700 active:scale-95 text-slate-200 font-medium flex items-center justify-center gap-1.5 border border-slate-700 transition-all text-[11px]"
            >
              <Briefcase className="w-3.5 h-3.5 text-slate-400" />
              <span>Channel Partner Portal</span>
            </button>
          </div>
        </div>

        {/* KamXApp Trust Pillars */}
        <div className="bg-slate-100 rounded-2xl p-4 border border-slate-200 space-y-2.5">
          <div className="text-xs font-bold text-slate-800 uppercase tracking-wider">KamXApp Trust Guarantee</div>
          <div className="grid grid-cols-2 gap-2 text-xs">
            <div className="bg-white p-2.5 rounded-xl border border-slate-200 flex items-start gap-2">
              <ShieldCheck className="w-4 h-4 text-blue-600 shrink-0 mt-0.5" />
              <div>
                <span className="font-bold text-slate-800 block text-[11px]">KYC Verified</span>
                <span className="text-[10px] text-slate-500">Background checked technicians</span>
              </div>
            </div>
            <div className="bg-white p-2.5 rounded-xl border border-slate-200 flex items-start gap-2">
              <UserCheck className="w-4 h-4 text-emerald-600 shrink-0 mt-0.5" />
              <div>
                <span className="font-bold text-slate-800 block text-[11px]">Rate Card Clarity</span>
                <span className="text-[10px] text-slate-500">No surprise quote escalations</span>
              </div>
            </div>
          </div>
        </div>
      </div>

      {/* Customer Mobile In-App Bottom Navigation */}
      <nav className="sticky bottom-0 bg-white border-t border-slate-200 px-3 py-2 flex items-center justify-around z-20 shadow-lg">
        <button
          type="button"
          className="flex flex-col items-center gap-1 text-blue-600 font-bold"
        >
          <Sparkles className="w-4 h-4" />
          <span className="text-[10px]">Explore</span>
        </button>

        <button
          type="button"
          onClick={() => setShowBookingsList(true)}
          className="flex flex-col items-center gap-1 text-slate-500 hover:text-blue-600 transition-colors"
        >
          <CalendarCheck className="w-4 h-4" />
          <span className="text-[10px]">Bookings ({customerBookings.length})</span>
        </button>

        <button
          type="button"
          onClick={() => setActiveRole('technician')}
          className="flex flex-col items-center gap-1 text-slate-500 hover:text-blue-600 transition-colors"
        >
          <Briefcase className="w-4 h-4" />
          <span className="text-[10px]">Partner</span>
        </button>

        <button
          type="button"
          onClick={() => setActiveRole('admin')}
          className="flex flex-col items-center gap-1 text-slate-700 hover:text-blue-600 transition-colors relative"
        >
          <span className="relative">
            <Shield className="w-4 h-4 text-blue-700" />
            <span className="w-1.5 h-1.5 rounded-full bg-emerald-500 absolute -top-0.5 -right-0.5" />
          </span>
          <span className="text-[10px] font-bold text-blue-900">Admin HQ</span>
        </button>
      </nav>

      {/* Customer Bookings Drawer */}
      {showBookingsList && (
        <div className="fixed inset-0 z-50 bg-black/60 backdrop-blur-xs flex flex-col justify-end">
          <div className="bg-white rounded-t-3xl max-h-[85vh] flex flex-col overflow-hidden animate-in slide-in-from-bottom">
            <div className="p-4 border-b border-slate-200 flex items-center justify-between">
              <div>
                <h3 className="font-bold text-slate-900 text-sm">Your Service Bookings</h3>
                <p className="text-[11px] text-slate-500">Live service tracking and payment records</p>
              </div>
              <button
                type="button"
                onClick={() => setShowBookingsList(false)}
                className="w-7 h-7 rounded-full bg-slate-100 flex items-center justify-center text-slate-600 hover:bg-slate-200"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <div className="overflow-y-auto p-4 space-y-3">
              {customerBookings.map(b => (
                <div
                  key={b.id}
                  onClick={() => {
                    setActiveBookingId(b.id);
                    setShowBookingsList(false);
                    setShowLiveTracking(true);
                  }}
                  className="bg-slate-50 hover:bg-blue-50/60 cursor-pointer p-3.5 rounded-2xl border border-slate-200 transition-colors space-y-2"
                >
                  <div className="flex items-center justify-between text-xs">
                    <span className="font-bold text-slate-900">{b.serviceTitle}</span>
                    <span className="text-[10px] font-bold uppercase px-2 py-0.5 rounded-full bg-blue-100 text-blue-800">
                      {b.status.replace(/_/g, ' ')}
                    </span>
                  </div>
                  <div className="flex items-center justify-between text-[11px] text-slate-500">
                    <span>Tech: {b.technicianName || 'Assigning soon...'}</span>
                    <span className="font-bold text-slate-800">{b.pricingStatus === 'quote_required' ? 'Final price pending' : `₹${b.totalAmount}`} ({b.paymentStatus})</span>
                  </div>
                </div>
              ))}
            </div>
          </div>
        </div>
      )}

      <CustomerComplaintPanel />

      {/* Booking Sheet Modal */}
      {selectedServiceToBook && (
        <ServiceBookingSheet
          service={selectedServiceToBook}
          onClose={() => setSelectedServiceToBook(null)}
          onSuccess={bookingId => {
            setSelectedServiceToBook(null);
            setActiveBookingId(bookingId);
            setShowLiveTracking(true);
          }}
        />
      )}

      {/* Live Tracking Overlay Modal */}
      {showLiveTracking && activeBooking && (
        <div className="fixed inset-0 z-40 bg-white flex flex-col">
          <LiveTrackingSheet
            booking={activeBooking}
            onBack={() => setShowLiveTracking(false)}
            onOpenReview={() => setShowReviewModal(true)}
          />
        </div>
      )}

      {/* Review Modal */}
      {showReviewModal && activeBooking && (
        <ReviewModal
          booking={activeBooking}
          onClose={() => setShowReviewModal(false)}
        />
      )}

      {/* Real-World Places: Hardware & Spare Parts Stores Modal */}
      {showNearbyStores && (
        <NearbyStoresModal onClose={() => setShowNearbyStores(false)} />
      )}
    </div>
  );
};
