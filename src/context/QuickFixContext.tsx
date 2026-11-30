import React, { createContext, useContext, useState, useEffect } from 'react';
import {
  Booking,
  BookingStatus,
  CommissionSettings,
  CustomerUser,
  PayoutRecord,
  PaymentMethod,
  PaymentStatus,
  ServiceCategoryType,
  ServiceItem,
  Technician,
  ActiveRole,
  AppUser,
  UserRole,
  AdminMasterPaymentConfig,
  WalletTransaction,
  ServiceZone,
  GeofenceValidationResult
} from '../types';
import { isAuthorizedAdminEmail } from '../types';
import {
  CURRENT_CUSTOMER,
  INITIAL_COMMISSION_SETTINGS,
  INITIAL_SERVICES,
  INITIAL_ADMIN_PAYMENT_CONFIG
} from '../data/mockData';
import { INITIAL_SERVICE_ZONES, calculateBoundingBox } from '../data/serviceZones';
import {
  seedServiceZonesIfEmpty,
  calculateHaversineDistanceKm,
  updateTechnicianFirestoreStatus
} from '../services/geofenceService';
import { auth, db, testFirestoreConnection } from '../lib/firebase';
import { doc, getDoc, setDoc, updateDoc, Timestamp, collection, onSnapshot } from 'firebase/firestore';
import { getIdTokenResult, signOut, User as FirebaseUser } from 'firebase/auth';

interface QuickFixContextType {
  // App-wide language preference
  language: "hi" | "en";
  setLanguage: (language: "hi" | "en") => void;
  // Role & View Mode
  activeRole: ActiveRole;
  setActiveRole: (role: ActiveRole) => void;
  viewMode: 'phone' | 'fullscreen';
  setViewMode: (mode: 'phone' | 'fullscreen') => void;
  showCodeInspector: boolean;
  setShowCodeInspector: (show: boolean) => void;
  showFirebaseConfig: boolean;
  setShowFirebaseConfig: (show: boolean) => void;
  showAuthModal: boolean;
  setShowAuthModal: (show: boolean) => void;
  showProfileDrawer: boolean;
  setShowProfileDrawer: (show: boolean) => void;

  // Authentication & Profile
  currentUser: AppUser | null;
  isAuthenticated: boolean;
  authenticateFirebaseCustomer: (params: { firebaseUser: FirebaseUser; displayName: string; email: string; address?: string; city: string; rememberMe: boolean }) => Promise<{ success: boolean; message?: string }>;
  authenticateUser: (params: {
    displayName: string;
    phoneNumber: string;
    email: string;
    role: UserRole;
    address?: string;
    city: string;
    trades?: ServiceCategoryType[];
    rememberMe: boolean;
  }) => { success: boolean; message?: string };
  authenticateVerifiedAdmin: (params: {
    displayName: string;
    phoneNumber: string;
    email: string;
    city: string;
  }) => Promise<{ success: boolean; message?: string }>;
  signInExistingPartner: () => Promise<{ success: boolean; message?: string }>;
  registerNewPartner: (params: {
    displayName: string;
    phoneNumber: string;
    email: string;
    trades: ServiceCategoryType[];
    experienceYears: number;
    city: string;
    address?: string;
    serviceArea?: { state: string; district: string; tehsil: string };
    qualificationType?: 'ITI Trade Certificate' | 'Skill India / NSDC Certified' | 'State Wireman/Plumber License' | 'Govt Polytechnic Diploma' | 'Experience-based practical assessment';
    qualificationRegNumber?: string;
    qualificationInstitute?: string;
    rememberMe: boolean;
  }) => Promise<{ success: boolean; message?: string }>;
  logoutUser: () => Promise<void>;
  updateCustomerAddress: (newAddr: {
    label: 'Home' | 'Work' | 'Other';
    addressLine: string;
    city: string;
    pincode: string;
  }) => void;

  // City & Services
  currentCity: string;
  setCurrentCity: (city: string) => void;
  services: ServiceItem[];
  selectedCategory: 'all' | ServiceCategoryType;
  setSelectedCategory: (cat: 'all' | ServiceCategoryType) => void;

  // Customer State & Backward Compatibility
  customer: CustomerUser;
  isCustomerLoggedIn: boolean;
  loginCustomer: (phone: string, name?: string) => void;
  registerCustomer: (name: string, phone: string, email: string, address: string) => void;
  logoutCustomer: () => void;

  // Bookings
  bookings: Booking[];
  activeBookingId: string | null;
  setActiveBookingId: (id: string | null) => void;
  createBooking: (params: {
    serviceId: string;
    scheduledDate: string;
    scheduledTimeSlot: string;
    address: string;
    notes?: string;
    paymentMethod: PaymentMethod;
  }) => Booking;
  submitCustomerBooking: (params: { serviceId: string; city: string; scheduledDate: string; scheduledTimeSlot: string; address: string; notes?: string; paymentMethod: PaymentMethod; serviceArea: { state: string; district: string; tehsil: string }; quantity: number; lineItems?: { serviceId: string; quantity: number }[]; customerLocation: { latitude: number; longitude: number } }) => Promise<{ success: boolean; bookingId?: string; message?: string }>;
  updateBookingStatus: (bookingId: string, status: BookingStatus, otpProvided?: string) => { success: boolean; message?: string };
  addReview: (bookingId: string, rating: number, comment: string, tags: string[]) => void;

  // Technicians & Partner App
  technicians: Technician[];
  currentTechnician: Technician;
  isTechnicianLoggedIn: boolean;
  loginTechnician: (phone: string) => boolean;
  registerTechnician: (data: {
    name: string;
    phone: string;
    email: string;
    trades: ServiceCategoryType[];
    experienceYears: number;
    city: string;
    qualificationType?: 'ITI Trade Certificate' | 'Skill India / NSDC Certified' | 'State Wireman/Plumber License' | 'Govt Polytechnic Diploma' | 'Experience-based practical assessment';
    qualificationRegNumber?: string;
    qualificationInstitute?: string;
    kycDocType?: 'Aadhaar' | 'PAN' | 'Skill India Certificate';
    kycDocNumber?: string;
    upiId?: string;
    initialDepositAmount?: number;
  }) => Promise<{ success: boolean; message?: string }>;
  logoutTechnician: () => void;
  serviceZones: ServiceZone[];
  updatePartnerDutyStatus: (online: boolean, location?: { latitude: number; longitude: number; accuracyMeters?: number }) => Promise<{ success: boolean; message: string }>;
  toggleTechnicianOnline: (
    techId: string,
    coords?: { lat: number; lng: number }
  ) => { success: boolean; message?: string; requiresGeofence?: boolean; validation?: GeofenceValidationResult };
  validateAndSetTechnicianOnline: (
    techId: string,
    locationData: { lat: number; lng: number; zoneId: string; zoneName: string; distanceToCenterKm: number }
  ) => Promise<{ success: boolean; message: string }>;
  updateServiceZoneRadius: (zoneId: string, newRadiusKm: number) => { success: boolean; message: string };
  toggleServiceZoneActive: (zoneId: string) => { success: boolean; message: string };
  approveTechnicianKyc: (techId: string) => void;
  rejectTechnicianKyc: (techId: string) => void;
  approveTechnicianQualification: (techId: string) => void;
  rejectTechnicianQualification: (techId: string, reason?: string) => void;
  updateTechnicianCustomCommission: (technicianId: string, commissionPct: number | null) => { success: boolean; message: string };

  // Admin Payment Control & Escrow
  adminPaymentConfig: AdminMasterPaymentConfig;
  updateAdminPaymentConfig: (config: Partial<AdminMasterPaymentConfig>) => void;
  adminApprovePayout: (payoutId: string) => { success: boolean; message: string };
  adminHoldPayout: (payoutId: string, reason: string) => { success: boolean; message: string };
  adminRejectPayout: (payoutId: string, reason: string) => { success: boolean; message: string };
  confirmPayoutSettlementWebhook: (payoutId: string, providerEventId: string, gatewayProvider?: string) => { success: boolean; message: string };
  adminIssueCustomerRefund: (bookingId: string, amount?: number, reason?: string) => { success: boolean; message: string };

  // Admin & Commissions & Partner Wallet
  commissionSettings: CommissionSettings;
  updateCommissionSettings: (settings: Partial<CommissionSettings>) => void;
  payouts: PayoutRecord[];
  requestPayout: (technicianId: string, amount: number) => { success: boolean; message: string };
  processPayout: (payoutId: string) => void;
  disbursePayout: (payoutId: string) => void;
  walletTransactions: WalletTransaction[];
  topupTechnicianWallet: (technicianId: string, amount: number) => { success: boolean; message: string };
  adminWalletBalance: number;

  // Admin Extended Management
  customers: CustomerUser[];
  deleteCustomer: (customerId: string) => void;
  toggleCustomerStatus: (customerId: string) => void;
  reassignBookingTechnician: (bookingId: string, technicianId: string) => Promise<{ success: boolean; message?: string }>;
  deleteBooking: (bookingId: string) => void;
  toggleTechnicianSuspension: (techId: string) => void;
  updateTechnicianRating: (techId: string, newRating: number) => void;
  addCustomerReviewReply: (bookingId: string, reply: string) => void;
  deleteReview: (bookingId: string) => void;
  updateBookingPaymentStatus: (bookingId: string, status: PaymentStatus, transactionRef?: string) => void;
  firestoreSyncStatus: { isConnected: boolean; lastSynced: string; latencyMs: number };
  triggerFirestoreSync: () => Promise<void>;
}

const QuickFixContext = createContext<QuickFixContextType | undefined>(undefined);

// Non-authoritative profile cache only; Firebase Auth remains the sole session authority.
const LOCAL_STORAGE_AUTH_KEY = 'kamxapp_profile_cache';

export const QuickFixProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  // Navigation & Role State
  const [activeRole, setActiveRole] = useState<ActiveRole>('customer');
  const [viewMode, setViewMode] = useState<'phone' | 'fullscreen'>('phone');
  const [showCodeInspector, setShowCodeInspector] = useState(false);
  const [showFirebaseConfig, setShowFirebaseConfig] = useState(false);
  const [showAuthModal, setShowAuthModal] = useState(false);
  const [showProfileDrawer, setShowProfileDrawer] = useState(false);

  // Localization & Services
  const [language, setLanguage] = useState<"hi" | "en">(() => {
    try {
      const current = localStorage.getItem('kamxapp_app_language');
      if (current === 'en' || current === 'hi') return current;
      const legacy = localStorage.getItem('quickfix_app_language');
      const migrated = legacy === 'en' ? 'en' : 'hi';
      localStorage.setItem('kamxapp_app_language', migrated);
      localStorage.removeItem('quickfix_app_language');
      return migrated;
    } catch { return 'hi'; }
  });
  useEffect(() => {
    try { localStorage.setItem('kamxapp_app_language', language); } catch { /* private browsing may disable storage */ }
  }, [language]);
  const [currentCity, setCurrentCity] = useState('');
  const [services] = useState<ServiceItem[]>(INITIAL_SERVICES);
  const [selectedCategory, setSelectedCategory] = useState<'all' | ServiceCategoryType>('all');

  // Unified Firebase Auth Session state
  // Local storage is not an authentication authority. Sessions must be re-established
  // by Firebase Authentication; in particular, never restore a client-stored admin role.
  const [currentUser, setCurrentUser] = useState<AppUser | null>(null);
  const [isAuthenticated, setIsAuthenticated] = useState<boolean>(false);

  // Customer State
  const [customer, setCustomer] = useState<CustomerUser>(CURRENT_CUSTOMER);
  const [isCustomerLoggedIn, setIsCustomerLoggedIn] = useState(false);

  // Technicians State
  // No sample partner records are loaded into the live admin or partner state.
  const [technicians, setTechnicians] = useState<Technician[]>([]);
  const [currentTechnician, setCurrentTechnician] = useState<Technician>({
    id: '',
    name: '',
    phone: '',
    email: '',
    trades: [],
    experienceYears: 0,
    city: '',
    rating: 0,
    totalJobsCompleted: 0,
    avatar: '',
    isOnline: false,
    isVerified: false,
    kycDocType: undefined,
    kycDocNumber: '',
    walletBalance: 0,
    bankAccount: { accountNumber: '', ifsc: '', upiId: '' },
    todayEarnings: 0,
    totalEarnings: 0,
    pendingPayout: 0
  });
  const [isTechnicianLoggedIn, setIsTechnicianLoggedIn] = useState(false);

  // Keep the Partner Portal aligned with Admin trade/KYC decisions without requiring logout.
  useEffect(() => {
    if (!isTechnicianLoggedIn || !currentTechnician.id) return;
    const partnerRef = doc(db, 'users', currentTechnician.id);
    const unsubscribe = onSnapshot(partnerRef, snapshot => {
      if (!snapshot.exists()) return;
      const data = snapshot.data();
      setCurrentTechnician(previous => ({
        ...previous,
        trades: Array.isArray(data.trades) ? data.trades : previous.trades,
        experienceYears: Number(data.experienceYears ?? previous.experienceYears),
        qualificationType: typeof data.qualificationType === 'string' ? data.qualificationType : '',
        qualificationRegNumber: typeof data.qualificationRegNumber === 'string' ? data.qualificationRegNumber : '',
        qualificationInstitute: typeof data.qualificationInstitute === 'string' ? data.qualificationInstitute : '',
        approvalStatus: typeof data.approvalStatus === 'string' ? data.approvalStatus : 'pending_audit',
        kycStatus: typeof data.kycStatus === 'string' ? data.kycStatus : 'not_submitted',
        tradeVerificationStatus: typeof data.tradeVerificationStatus === 'string' ? data.tradeVerificationStatus : (data.isVerified === true && data.approvalStatus === 'approved' ? 'verified' : 'pending'),
        tradeVerificationNote: typeof data.tradeVerificationNote === 'string' ? data.tradeVerificationNote : '',
        tradeVerifiedAt: data.tradeVerifiedAt ? String(data.tradeVerifiedAt) : '',
        tradeVerifiedBy: typeof data.tradeVerifiedBy === 'string' ? data.tradeVerifiedBy : '',
        isVerified: data.isVerified === true,
        isOnline: data.isOnline === true,
        isSuspended: data.isSuspended === true
      }));
    }, error => {
      console.error('Partner verification status listener failed:', error);
    });
    return unsubscribe;
  }, [isTechnicianLoggedIn, currentTechnician.id]);

  // Commissions & Payouts & Admin Gateway Control
  const [commissionSettings, setCommissionSettings] = useState<CommissionSettings>(INITIAL_COMMISSION_SETTINGS);
  const [payouts, setPayouts] = useState<PayoutRecord[]>([]);
  const [adminPaymentConfig, setAdminPaymentConfig] = useState<AdminMasterPaymentConfig>({
    ...INITIAL_ADMIN_PAYMENT_CONFIG,
    merchantName: 'Payment account not configured',
    merchantVpa: '',
    bankName: '',
    bankAccountNumber: '',
    bankIfsc: '',
    gatewayProvider: 'Not configured',
    merchantId: '',
    escrowEnabled: false
  });
  const [walletTransactions, setWalletTransactions] = useState<WalletTransaction[]>([]);
  const [adminWalletBalance, setAdminWalletBalance] = useState<number>(0);
  const [serviceZones, setServiceZones] = useState<ServiceZone[]>(INITIAL_SERVICE_ZONES);

  // Initialize service zones from Firestore / seed defaults on boot
  useEffect(() => {
    seedServiceZonesIfEmpty().then((zones) => {
      if (zones && zones.length > 0) {
        setServiceZones(zones);
      }
    });
  }, []);

  // Bookings State
  const [bookings, setBookings] = useState<Booking[]>([]);
  const [activeBookingId, setActiveBookingId] = useState<string | null>(null);

  // Admin reads the canonical server-side booking collection; never rely on local/demo booking state.
  useEffect(() => {
    if (currentUser?.role !== 'admin') return;
    let cancelled = false;
    const loadAdminBookings = async () => {
      const firebaseUser = auth.currentUser;
      if (!firebaseUser || firebaseUser.uid !== currentUser.uid) return;
      try {
        const token = await firebaseUser.getIdToken();
        const response = await fetch('/api/admin/bookings', {
          headers: { Authorization: `Bearer ${token}` }
        });
        const result = await response.json().catch(() => ({}));
        if (!response.ok || !result.success || !Array.isArray(result.bookings)) {
          throw new Error(result.error || 'Admin booking feed could not be loaded.');
        }
        if (cancelled) return;
        const mapped = result.bookings.map((item: any) => ({
          id: String(item.id || ''),
          serviceId: String(item.serviceId || ''),
          serviceTitle: String(item.serviceTitle || 'KamXApp Service'),
          category: item.category || 'other',
          customerName: String(item.customerName || ''),
          customerPhone: String(item.customerPhone || ''),
          customerAddress: String(item.customerAddress || ''),
          city: String(item.city || ''),
          pincode: String(item.pincode || ''),
          state: String(item.state || ''),
          district: String(item.district || ''),
          tehsil: String(item.tehsil || ''),
          scheduledDate: String(item.scheduledDate || ''),
          scheduledTimeSlot: String(item.scheduledTimeSlot || ''),
          notes: String(item.notes || ''),
          lineItems: Array.isArray(item.lineItems) ? item.lineItems : [],
          quoteRange: item.quoteRange || undefined,
          pricingStatus: String(item.pricingStatus || ''),
          status: item.status || 'requested',
          technicianId: item.technicianId || undefined,
          technicianName: item.technicianName || undefined,
          technicianPhone: item.technicianPhone || undefined,
          startOtp: '',
          price: Number(item.price || 0),
          visitingCharges: Number(item.visitingCharges || 0),
          discount: Number(item.discount || 0),
          taxes: Number(item.taxes || 0),
          totalAmount: Number(item.totalAmount || 0),
          commissionRate: Number(item.commissionRate || 0),
          adminCommission: Number(item.adminCommission || 0),
          technicianPayout: Number(item.technicianPayout || 0),
          // Never silently label a missing server payment method as Cash.
          paymentMethod: item.paymentMethod || 'unknown',
          paymentStatus: item.paymentStatus || 'pending',
          transactionRef: item.transactionRef || undefined,
          paidAt: String(item.paidAt || ''),
          review: item.review ? {
            rating: Number(item.review.rating || 0),
            comment: String(item.review.comment || ''),
            tags: Array.isArray(item.review.tags) ? item.review.tags : [],
            createdAt: String(item.review.createdAt || ''),
            adminReply: String(item.review.adminReply || '')
          } : undefined,
          acceptedAt: String(item.acceptedAt || ''),
          serviceDeadline: String(item.serviceDeadline || ''),
          updatedAt: String(item.updatedAt || ''),
          createdAt: String(item.createdAt || '')
        })) as Booking[];
        setBookings(mapped);
      } catch (error) {
        console.error('Canonical admin booking sync failed:', error);
      }
    };
    void loadAdminBookings();
    // Keep the Admin booking board aligned with the same server records customers
    // and Channel Partners see. A one-time load left Admin permanently stale.
    const refreshTimer = window.setInterval(() => { void loadAdminBookings(); }, 20000);
    return () => {
      cancelled = true;
      window.clearInterval(refreshTimer);
    };
  }, [currentUser?.uid, currentUser?.role]);


  // Load canonical Customer and Channel Partner directory for the Web Admin.
  // This is server-authorized and replaces the previously empty preview-only arrays.
  useEffect(() => {
    if (currentUser?.role !== 'admin') {
      setCustomers([]);
      setTechnicians([]);
      return;
    }
    let cancelled = false;
    const loadAdminUsers = async () => {
      const firebaseUser = auth.currentUser;
      if (!firebaseUser || firebaseUser.uid !== currentUser.uid) return;
      try {
        const token = await firebaseUser.getIdToken();
        const response = await fetch('/api/admin/users', {
          headers: { Authorization: `Bearer ${token}`, Accept: 'application/json' }
        });
        const result = await response.json().catch(() => ({}));
        if (!response.ok || !result.success) throw new Error(result.error || 'Admin account directory could not be loaded.');
        if (cancelled) return;
        const customerRows = Array.isArray(result.customers) ? result.customers : [];
        const partnerRows = Array.isArray(result.partners) ? result.partners : [];
        setCustomers(customerRows.map((item: any) => ({
          id: String(item.uid || ''),
          name: String(item.displayName || ''),
          phone: String(item.phoneNumber || ''),
          email: String(item.email || ''),
          status: item.isSuspended ? 'suspended' : 'active',
          addresses: item.address ? [{
            id: 'addr-main', label: 'Home', addressLine: String(item.address),
            city: String(item.city || ''), pincode: String(item.pincode || '')
          }] : []
        })));
        setTechnicians(partnerRows.map((item: any) => ({
          id: String(item.uid || ''),
          quickFixId: String(item.quickFixId || ''),
          name: String(item.displayName || ''),
          phone: String(item.phoneNumber || ''),
          email: String(item.email || ''),
          trades: Array.isArray(item.trades) ? item.trades : [],
          experienceYears: Number(item.experienceYears || 0),
          qualificationType: String(item.qualificationType || ''),
          qualificationRegNumber: String(item.qualificationRegNumber || ''),
          qualificationInstitute: String(item.qualificationInstitute || ''),
          city: String(item.city || ''),
          rating: Number(item.rating || 0),
          totalJobsCompleted: Number(item.totalJobsCompleted || 0),
          avatar: '',
          isOnline: item.isOnline === true,
          isVerified: item.isVerified === true,
          isSuspended: item.isSuspended === true,
          approvalStatus: item.approvalStatus === 'approved' || item.approvalStatus === 'basic_profile_approved' || item.approvalStatus === 'rejected' ? item.approvalStatus : 'pending_audit',
          kycStatus: String(item.kycStatus || 'not_submitted'),
          tradeVerificationStatus: String(item.tradeVerificationStatus || (item.isVerified === true && item.approvalStatus === 'approved' ? 'verified' : 'pending')),
          tradeVerificationNote: String(item.tradeVerificationNote || ''),
          tradeVerifiedAt: String(item.tradeVerifiedAt || ''),
          tradeVerifiedBy: String(item.tradeVerifiedBy || ''),
          kycDocType: undefined,
          kycDocNumber: '',
          walletBalance: Number(item.walletBalance || 0),
          bankAccount: { accountNumber: '', ifsc: '', upiId: '' },
          todayEarnings: 0,
          totalEarnings: 0,
          pendingPayout: 0
        })));
      } catch (error) {
        console.error('Admin customer/partner directory sync failed:', error);
        if (!cancelled) {
          setCustomers([]);
          setTechnicians([]);
        }
      }
    };
    void loadAdminUsers();
    // Refresh customer and partner directories so approvals/status changes are
    // reflected without requiring an Admin logout or page reload.
    const refreshTimer = window.setInterval(() => { void loadAdminUsers(); }, 30000);
    return () => {
      cancelled = true;
      window.clearInterval(refreshTimer);
    };
  }, [currentUser?.uid, currentUser?.role]);

  // Sync customer details when currentUser changes
  useEffect(() => {
    if (currentUser && currentUser.role === 'customer') {
      // Never substitute a hard-coded Bengaluru location for a customer's real service area.
      if (currentUser.city.trim()) setCurrentCity(currentUser.city.trim());
      setCustomer(prev => ({
        ...prev,
        name: currentUser.displayName,
        phone: currentUser.phoneNumber,
        email: currentUser.email,
        addresses: currentUser.address
          ? [
              {
                id: 'addr-main',
                label: 'Home',
                addressLine: currentUser.address,
                city: currentUser.city,
                pincode: currentUser.pincode || ''
              },
              ...prev.addresses.filter(a => a.label !== 'Home')
            ]
          : prev.addresses
      }));
    }
  }, [currentUser]);

  // Authentication Methods
  const authenticateFirebaseCustomer = async ({ firebaseUser, displayName, email, address, city, rememberMe }: { firebaseUser: FirebaseUser; displayName: string; email: string; address?: string; city: string; rememberMe: boolean }): Promise<{ success: boolean; message?: string }> => {
    try {
      const profileRef = doc(db, 'users', firebaseUser.uid);
      const existing = await getDoc(profileRef);
      if (existing.exists()) {
        const data = existing.data();
        const hasCustomerAccess = data.role === 'CUSTOMER' ||
          (Array.isArray(data.roles) && data.roles.includes('CUSTOMER'));
        if (!hasCustomerAccess || data.isVerified !== false) {
          return { success: false, message: 'This phone number is not registered for customer access. Please contact support.' };
        }
      }

      const idToken = await firebaseUser.getIdToken(true);
      const registrationResponse = await fetch('/api/customers/register', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${idToken}` },
        body: JSON.stringify({
          displayName: displayName.trim() || firebaseUser.displayName || 'KamXApp Customer',
          email: email.trim() || firebaseUser.email || '',
          address: address?.trim() || '',
          city: city.trim()
        })
      });
      const registrationResult = await registrationResponse.json().catch(() => ({}));
      if (!registrationResponse.ok || !registrationResult.success || typeof registrationResult.quickFixId !== 'string') {
        return { success: false, message: registrationResult.error || 'KamXApp ID could not be issued. Please retry.' };
      }

      const userObj: AppUser = {
        uid: firebaseUser.uid,
        quickFixId: registrationResult.quickFixId,
        phoneNumber: firebaseUser.phoneNumber || '',
        displayName: displayName.trim() || firebaseUser.displayName || 'KamXApp Customer',
        email: email.trim() || firebaseUser.email || '',
        role: 'customer',
        address: address?.trim() || undefined,
        city,
        createdAt: new Date().toISOString()
      };
      setCurrentUser(userObj);
      if (city.trim()) setCurrentCity(city.trim());
      setIsAuthenticated(true);
      setIsCustomerLoggedIn(true);
      setCustomer(prev => ({
        ...prev,
        id: firebaseUser.uid,
        name: userObj.displayName,
        phone: userObj.phoneNumber,
        email: userObj.email,
        addresses: address?.trim() ? [{ id: 'addr-main', label: 'Home', addressLine: address.trim(), city, pincode: '' }, ...prev.addresses.filter(a => a.label !== 'Home')] : prev.addresses
      }));
      if (rememberMe) localStorage.setItem(LOCAL_STORAGE_AUTH_KEY, JSON.stringify(userObj));
      else localStorage.removeItem(LOCAL_STORAGE_AUTH_KEY);
      setActiveRole('customer');
      return { success: true };
    } catch (error: any) {
      const code = typeof error?.code === 'string' ? error.code : 'unknown';
      // Log only the Firebase error code; never log phone numbers or profile data.
      console.warn('Firebase customer profile save failed:', code);
      const messages: Record<string, string> = {
        'permission-denied': 'Phone verified, but Firestore denied saving your profile. The latest Firestore security rules must be published to the configured Firebase project.',
        'unauthenticated': 'Phone verified, but Firebase no longer sees an authenticated session. Refresh and sign in again.',
        'unavailable': 'Phone verified, but Firestore is temporarily unavailable. Check your internet and try again.',
        'already-exists': 'A profile already exists for this account. Sign out and sign in again.',
        'failed-precondition': 'Phone verified, but Firestore is not ready. Check that the default Firestore database exists.'
      };
      return {
        success: false,
        message: messages[code] || `Phone verified, but the customer profile could not be saved (Firestore: ${code}). Please retry; if it continues, share only this error code.`
      };
    }
  };

  const authenticateUser = (_params: {
    displayName: string;
    phoneNumber: string;
    email: string;
    role: UserRole;
    address?: string;
    city: string;
    trades?: ServiceCategoryType[];
    rememberMe: boolean;
  }): { success: boolean; message?: string } => ({
    success: false,
    message: 'Legacy demo sign-in is disabled. Use the verified Firebase customer or admin sign-in flow; no local-only session was created.'
  });

  const authenticateVerifiedAdmin = async ({
    displayName,
    phoneNumber,
    email,
    city
  }: {
    displayName: string;
    phoneNumber: string;
    email: string;
    city: string;
  }): Promise<{ success: boolean; message?: string }> => {
    const firebaseUser = auth.currentUser;
    if (!firebaseUser) {
      return { success: false, message: 'Firebase sign-in is required before admin access.' };
    }

    try {
      const tokenResult = await getIdTokenResult(firebaseUser, true);
      const verifiedEmail = (tokenResult.claims.email as string | undefined) || firebaseUser.email || '';
      if (
        tokenResult.claims.admin !== true ||
        verifiedEmail.trim().toLowerCase() !== email.trim().toLowerCase() ||
        !isAuthorizedAdminEmail(verifiedEmail)
      ) {
        return { success: false, message: 'Admin access denied: a server-issued admin claim and authorized email are required.' };
      }

      const adminUser: AppUser = {
        uid: firebaseUser.uid,
        phoneNumber: firebaseUser.phoneNumber || phoneNumber,
        displayName: firebaseUser.displayName || displayName,
        email: verifiedEmail,
        role: 'admin',
        city,
        createdAt: new Date().toISOString()
      };

      setCurrentUser(adminUser);
      setIsAuthenticated(true);
      setActiveRole('admin');
      // Firebase Authentication persistence is authoritative; never restore an admin role from localStorage.
      return { success: true };
    } catch (error) {
      console.warn('Firebase admin claim verification failed:', error);
      return { success: false, message: 'Unable to verify the Firebase administrator session.' };
    }
  };

  const registerNewPartner: QuickFixContextType['registerNewPartner'] = async (params) => {
    const firebaseUser = auth.currentUser;
    if (!firebaseUser) return { success: false, message: 'Please verify your mobile number with Firebase OTP first.' };
    try {
      const idToken = await firebaseUser.getIdToken(true);
      const response = await fetch('/api/partners/register', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${idToken}` },
        body: JSON.stringify({
          displayName: params.displayName,
          email: params.email,
          trades: params.trades,
          experienceYears: params.experienceYears,
          city: params.city,
          address: params.address || '',
          ...(params.serviceArea ? { serviceArea: params.serviceArea } : {}),
          ...(params.qualificationType ? { qualificationType: params.qualificationType } : {}),
          ...(params.qualificationRegNumber?.trim() ? { qualificationRegNumber: params.qualificationRegNumber.trim() } : {}),
          ...(params.qualificationInstitute?.trim() ? { qualificationInstitute: params.qualificationInstitute.trim() } : {})
        })
      });
      const result = await response.json().catch(() => ({}));
      if (!response.ok || !result.success) return { success: false, message: result.error || 'Partner registration could not be completed.' };
      const partnerUser: AppUser = {
        uid: firebaseUser.uid,
        phoneNumber: firebaseUser.phoneNumber || params.phoneNumber,
        displayName: params.displayName.trim(),
        email: params.email.trim().toLowerCase(),
        role: 'technician',
        quickFixId: result.quickFixId || '',
        city: params.city.trim(),
        address: params.address?.trim() || '',
        trades: params.trades,
        experienceYears: params.experienceYears,
        approvalStatus: 'pending_audit',
        isVerified: false,
        createdAt: new Date().toISOString()
      };
      setCurrentUser(partnerUser);
      setIsAuthenticated(true);
      setCurrentTechnician(prev => ({ ...prev, id: firebaseUser.uid, name: partnerUser.displayName, phone: partnerUser.phoneNumber, email: partnerUser.email, trades: params.trades, experienceYears: params.experienceYears, city: params.city, qualificationType: params.qualificationType, qualificationRegNumber: params.qualificationRegNumber || '', qualificationInstitute: params.qualificationInstitute || '', isOnline: false, isVerified: false, approvalStatus: 'pending_audit', kycStatus: 'not_submitted', tradeVerificationStatus: 'pending', walletBalance: 0 }));
      setIsTechnicianLoggedIn(true);
      setActiveRole('technician');
      return { success: true, message: result.message || 'Basic partner profile created. KYC approval is pending.' };
    } catch (error) {
      console.warn('Secure partner registration request failed:', error);
      return { success: false, message: 'Network or server error. Your partner profile was not confirmed; please try again.' };
    }
  };

  const signInExistingPartner: QuickFixContextType['signInExistingPartner'] = async () => {
    const firebaseUser = auth.currentUser;
    if (!firebaseUser) return { success: false, message: 'Please verify your registered partner mobile number with Firebase OTP first.' };
    try {
      const idToken = await firebaseUser.getIdToken(true);
      const response = await fetch('/api/partners/profile', {
        method: 'GET',
        headers: { Authorization: `Bearer ${idToken}`, Accept: 'application/json' }
      });
      const result = await response.json().catch(() => ({}));
      if (!response.ok || !result.success || !result.profile) {
        // Do not leave a customer or unknown account signed in under the Partner tab.
        if (response.status === 403 || response.status === 404) await signOut(auth);
        return { success: false, message: result.error || 'Registered Channel Partner account could not be verified.' };
      }
      const profile = result.profile;
      const trades = Array.isArray(profile.trades) ? profile.trades : [];
      const partnerUser: AppUser = {
        uid: profile.uid,
        quickFixId: profile.quickFixId || '',
        phoneNumber: profile.phoneNumber,
        displayName: profile.displayName,
        email: profile.email,
        role: 'technician',
        city: profile.city,
        address: profile.address,
        trades,
        experienceYears: profile.experienceYears,
        approvalStatus: profile.approvalStatus,
        isVerified: profile.isVerified,
        createdAt: new Date().toISOString()
      };
      setCurrentUser(partnerUser);
      setIsAuthenticated(true);
      setIsTechnicianLoggedIn(true);
      setCurrentTechnician(prev => ({
        ...prev,
        id: profile.uid,
        name: profile.displayName,
        phone: profile.phoneNumber,
        email: profile.email,
        city: profile.city,
        trades,
        experienceYears: profile.experienceYears,
        isOnline: profile.isOnline,
        isVerified: profile.isVerified,
        approvalStatus: profile.approvalStatus,
        kycStatus: profile.kycStatus || 'not_submitted',
        tradeVerificationStatus: profile.tradeVerificationStatus || (profile.isVerified === true && profile.approvalStatus === 'approved' ? 'verified' : 'pending'),
        tradeVerificationNote: profile.tradeVerificationNote || '',
        qualificationType: profile.qualificationType || '',
        qualificationRegNumber: profile.qualificationRegNumber || '',
        qualificationInstitute: profile.qualificationInstitute || '',
        kycDocType: profile.kycDocType || undefined,
        walletBalance: profile.walletBalance,
        securityDepositPaid: profile.securityDepositPaid
      }));
      setActiveRole('technician');
      return { success: true, message: profile.isSuspended
        ? 'Login successful. Your account is suspended; contact support before accepting jobs.'
        : profile.approvalStatus === 'approved'
          ? 'Login successful. Your KYC and Admin approval are complete.'
          : profile.approvalStatus === 'basic_profile_approved'
            ? 'Login successful. Basic profile approved; trade and KYC review statuses are shown in your Partner Portal.'
            : 'Login successful. Your partner profile is awaiting basic Admin review.' };
    } catch (error) {
      console.warn('Secure partner sign-in failed:', error);
      return { success: false, message: 'Network or server error. Please try partner login again.' };
    }
  };

  const logoutUser = async (): Promise<void> => {
    try {
      await signOut(auth);
    } catch (error) {
      console.warn('Firebase sign-out failed:', error);
      throw error;
    } finally {
      setCurrentUser(null);
      setIsAuthenticated(false);
      setIsCustomerLoggedIn(false);
      setIsTechnicianLoggedIn(false);
      try {
        localStorage.removeItem(LOCAL_STORAGE_AUTH_KEY);
      } catch {
        // ignore
      }
    }
  };

  const updateCustomerAddress = (newAddr: {
    label: 'Home' | 'Work' | 'Other';
    addressLine: string;
    city: string;
    pincode: string;
  }) => {
    const item = {
      id: `addr-${Date.now()}`,
      ...newAddr
    };
    setCustomer(prev => ({
      ...prev,
      addresses: [item, ...prev.addresses]
    }));
    if (currentUser) {
      const updated = { ...currentUser, address: newAddr.addressLine };
      setCurrentUser(updated);
      try {
        localStorage.setItem(LOCAL_STORAGE_AUTH_KEY, JSON.stringify(updated));
      } catch {
        // ignore
      }
    }
  };

  // Backward-compatible Customer Auth
  const loginCustomer = (_phone: string, _name?: string) => {
    // Legacy local-only sign-in is disabled; Firebase Authentication is required.
    setIsCustomerLoggedIn(false);
  };

  const registerCustomer = (_name: string, _phone: string, _email: string, _address: string) => {
    // Legacy local-only registration is disabled; no local customer account is created.
    setIsCustomerLoggedIn(false);
  };

  const logoutCustomer = () => {
    setIsCustomerLoggedIn(false);
  };

  // Technician Auth
  const loginTechnician = (_phone: string) => {
    // Partner authentication must be backed by Firebase identity and a
    // server-verified partner record. Never authenticate against mock data.
    setIsTechnicianLoggedIn(false);
    return false;
  };

  const registerTechnician = async (data: {
    name: string;
    phone: string;
    email: string;
    trades: ServiceCategoryType[];
    experienceYears: number;
    city: string;
    qualificationType?: 'ITI Trade Certificate' | 'Skill India / NSDC Certified' | 'State Wireman/Plumber License' | 'Govt Polytechnic Diploma' | 'Experience-based practical assessment';
    qualificationRegNumber?: string;
    qualificationInstitute?: string;
    kycDocType?: 'Aadhaar' | 'PAN' | 'Skill India Certificate';
    kycDocNumber?: string;
    upiId?: string;
    initialDepositAmount?: number;
  }): Promise<{ success: boolean; message?: string }> => {
    // Only trade qualification details are sent for manual review. KYC identifiers, UPI and deposits are never sent.
    return registerNewPartner({
      displayName: data.name,
      phoneNumber: data.phone,
      email: data.email,
      trades: data.trades,
      experienceYears: data.experienceYears,
      city: data.city,
      qualificationType: data.qualificationType,
      qualificationRegNumber: data.qualificationRegNumber,
      qualificationInstitute: data.qualificationInstitute,
      rememberMe: true
    });
  };

  const logoutTechnician = () => {
    setIsTechnicianLoggedIn(false);
  };

  const updatePartnerDutyStatus: QuickFixContextType['updatePartnerDutyStatus'] = async (online, location) => {
    const firebaseUser = auth.currentUser;
    if (!firebaseUser) return { success: false, message: 'Please sign in again with your verified Channel Partner account.' };
    if (online && !location) return { success: false, message: 'Live GPS location is required to go online.' };
    try {
      const idToken = await firebaseUser.getIdToken();
      const response = await fetch('/api/partners/duty-status', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${idToken}` },
        body: JSON.stringify({ online, ...(location ? { location } : {}) })
      });
      const result = await response.json().catch(() => ({}));
      if (!response.ok || !result.success) return { success: false, message: result.error || 'Partner duty status could not be updated.' };
      setCurrentTechnician(prev => ({
        ...prev,
        id: firebaseUser.uid,
        isOnline: result.isOnline === true,
        walletBalance: typeof result.walletBalance === 'number' ? result.walletBalance : prev.walletBalance
      }));
      return { success: true, message: online ? 'You are now online and eligible to receive nearby service requests.' : 'You are now offline.' };
    } catch {
      return { success: false, message: 'Network/server error. Duty status was not confirmed; please retry.' };
    }
  };

  const toggleTechnicianOnline = (
    _techId: string,
    _coords?: { lat: number; lng: number }
  ): { success: boolean; message?: string; requiresGeofence?: boolean; validation?: GeofenceValidationResult } => ({
    success: false,
    message: 'Partner online status is disabled until trusted server-side identity, verification and GPS checks are deployed.'
  });

  const validateAndSetTechnicianOnline = async (
    _techId: string,
    _locationData: { lat: number; lng: number; zoneId: string; zoneName: string; distanceToCenterKm: number }
  ): Promise<{ success: boolean; message: string }> => ({
    success: false,
    message: 'GPS verification cannot activate a partner from the client. Trusted server-side verification is not configured.'
  });

  const updateServiceZoneRadius = (_zoneId: string, _newRadiusKm: number): { success: boolean; message: string } => ({
    success: false,
    message: 'Service-zone radius changes require trusted server-side admin authorization. No zone setting was changed.'
  });

  const toggleServiceZoneActive = (_zoneId: string): { success: boolean; message: string } => ({
    success: false,
    message: 'Service-zone changes require trusted server-side admin authorization. No zone setting was changed.'
  });

  const approveTechnicianQualification = (_techId: string) => {
    console.warn('KYC approval is disabled: document review and server-side admin authorization are not configured. No partner was verified.');
  };

  const rejectTechnicianQualification = (_techId: string, _reason?: string) => {
    console.warn('KYC rejection is disabled until trusted server-side admin authorization and an audit trail are configured. No partner record changed.');
  };

  const approveTechnicianKyc = (techId: string) => {
    approveTechnicianQualification(techId);
  };

  const rejectTechnicianKyc = (techId: string) => {
    rejectTechnicianQualification(techId);
  };

  // Admin Custom Commission Override Per Service Provider
  const updateTechnicianCustomCommission = (_technicianId: string, _commissionPct: number | null): { success: boolean; message: string } => ({
    success: false,
    message: 'Partner commission changes require trusted server-side admin authorization and audit logging. No rate was changed.'
  });

  // Commission & Payouts & Admin Payment Control
  const updateCommissionSettings = (_newSettings: Partial<CommissionSettings>) => {
    console.warn('Commission changes are disabled: trusted server-side admin authorization and audit logging are not configured. No settings changed.');
  };

  const updateAdminPaymentConfig = (_config: Partial<AdminMasterPaymentConfig>) => {
    console.warn('Payment configuration changes are disabled until a trusted server-side admin workflow is deployed. No settings changed.');
  };

  // Technician requests payout -> Held in Admin Escrow awaiting Admin Approval
  // Payouts remain disabled until a verified server-side wallet ledger is available.
  const requestPayout = (_technicianId: string, _amount: number): { success: boolean; message: string } => {
    return {
      success: false,
      message: 'Payout requests are temporarily disabled until the secure server-side wallet ledger and payment provider are configured. No funds have been reserved or transferred.'
    };
  };

  const topupTechnicianWallet = (_technicianId: string, _amount: number): { success: boolean; message: string } => {
    return {
      success: false,
      message: 'Wallet top-ups are not enabled yet. Connect a verified payment provider and server-side ledger first. No wallet balance has been changed.'
    };
  };

  // Admin approves payout: marks as 'processing' awaiting payment provider webhook confirmation
  // CRITICAL: Does NOT mark settled immediately and does NOT generate fake UTRs
  const adminApprovePayout = (_payoutId: string): { success: boolean; message: string } => ({
    success: false,
    message: 'Payout release is disabled until a trusted server-side payment integration is deployed. No payout was approved or sent.'
  });

  const adminHoldPayout = (_payoutId: string, _reason: string): { success: boolean; message: string } => ({
    success: false,
    message: 'Payout hold changes require the trusted server-side audit workflow. No payout record was changed.'
  });

  // Admin rejects payout: strictly restores the reserved amount to the technician's wallet balance
  const adminRejectPayout = (_payoutId: string, _reason: string): { success: boolean; message: string } => ({
    success: false,
    message: 'Payout rejection and wallet reversal require an atomic server-side ledger transaction. No wallet balance was changed.'
  });

  // Payment Provider Webhook Confirmation: Only this marks payout as 'settled'
  // Client-side code must never settle payouts. Only a verified server webhook
  // may perform this transition after signature verification and idempotency checks.
  const confirmPayoutSettlementWebhook = (
    _payoutId: string,
    _providerEventId: string,
    _gatewayProvider = 'Verified Payment Webhook'
  ): { success: boolean; message: string } => ({
    success: false,
    message: 'Payout settlement is disabled in the client. A verified payment-provider webhook on the trusted server is required.'
  });

  const adminIssueCustomerRefund = (
    _bookingId: string,
    _amount?: number,
    _reason?: string
  ): { success: boolean; message: string } => ({
    success: false,
    message: 'Refunds are disabled until a verified payment-provider refund API and server-side audit trail are configured. No refund was sent.'
  });

  const processPayout = (payoutId: string) => {
    adminApprovePayout(payoutId);
  };

  // Create Booking
  const createBooking = ({
    serviceId,
    scheduledDate,
    scheduledTimeSlot,
    address,
    notes,
    paymentMethod
  }: {
    serviceId: string;
    scheduledDate: string;
    scheduledTimeSlot: string;
    address: string;
    notes?: string;
    paymentMethod: PaymentMethod;
  }): Booking => {
    const service = services.find(s => s.id === serviceId) || services[0];
    
    const cityPincodes: Record<string, string> = {
      'Indore': '452001',
      'Bhopal': '462016',
      'Ujjain': '456010',
      'Dewas': '455001',
      'Bengaluru': '560034',
      'Mumbai': '400053',
      'Delhi-NCR': '110048',
      'Hyderabad': '500033'
    };

    // Assignment is performed only by the trusted backend after partner
    // availability, verification, wallet and service-area checks.
    const visitingCharges = commissionSettings.platformConvenienceFee;
    const price = service.startingPrice;
    const discount = 20;
    const taxableSubtotal = price + visitingCharges - discount;
    const taxes = Math.round((taxableSubtotal * commissionSettings.gstPct) / 100);
    const totalAmount = taxableSubtotal + taxes;

    // Market-rate model: QuickFix does not deduct per-booking commission.
    // The displayed service price is the partner's service earning; customer-side
    // visiting charges, discounts and taxes remain separate booking components.
    // Legacy commission settings are retained for historical records only.
    const commissionPct = 0;
    const adminCommission = 0;
    const technicianPayout = price;

    const newBookingId = `QF-${Math.floor(7050 + Math.random() * 900)}`;

    const newBooking: Booking = {
      id: newBookingId,
      serviceId: service.id,
      serviceTitle: service.title,
      category: service.category,
      customerName: customer.name,
      customerPhone: customer.phone,
      customerAddress: address,
      city: currentCity,
      pincode: cityPincodes[currentCity] || '',
      scheduledDate,
      scheduledTimeSlot,
      notes,
      status: 'requested',
      startOtp: '',
      price,
      visitingCharges,
      discount,
      taxes,
      totalAmount,
      commissionRate: commissionPct,
      effectiveCommissionRate: commissionPct,
      adminCommission,
      technicianPayout,
      paymentMethod,
      // A booking is never marked paid by choosing UPI; only a verified gateway
      // webhook may confirm payment.
      paymentStatus: 'pending',
      createdAt: new Date().toISOString()
    };

    setBookings(prev => [newBooking, ...prev]);
    setActiveBookingId(newBooking.id);
    return newBooking;
  };

  // Persist a safe customer booking request. Assignment, OTP, payment and wallet
  // transitions remain server-owned; selecting UPI/cash never collects money.
  const submitCustomerBooking = async ({
    serviceId,
    city,
    scheduledDate,
    scheduledTimeSlot,
    address,
    notes,
    paymentMethod,
    serviceArea,
    quantity,
    lineItems,
    customerLocation
  }: {
    serviceId: string;
    city: string;
    scheduledDate: string;
    scheduledTimeSlot: string;
    address: string;
    notes?: string;
    paymentMethod: PaymentMethod;
    serviceArea: { state: string; district: string; tehsil: string };
    quantity: number;
    lineItems?: { serviceId: string; quantity: number }[];
    customerLocation: { latitude: number; longitude: number };
  }): Promise<{ success: boolean; bookingId?: string; message?: string }> => {
    const firebaseUser = auth.currentUser;
    if (!firebaseUser || !isAuthenticated || currentUser?.role !== 'customer' || currentUser.uid !== firebaseUser.uid) {
      return { success: false, message: 'Please sign in with your verified customer account before booking.' };
    }
    if (!address.trim() || !scheduledDate.trim() || !scheduledTimeSlot.trim()) {
      return { success: false, message: 'Please select a service date, time slot and complete address.' };
    }
    const service = services.find(item => item.id === serviceId);
    if (!service) return { success: false, message: 'Selected service was not found. Please choose it again.' };

    try {
      const idToken = await firebaseUser.getIdToken();
      const response = await fetch('/api/bookings', {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          Authorization: `Bearer ${idToken}`
        },
        body: JSON.stringify({
          serviceId,
          city: city.trim(),
          scheduledDate,
          scheduledTimeSlot,
          address: address.trim(),
          notes: (notes || '').trim().slice(0, 500),
          paymentMethod,
          serviceArea,
          quantity,
          ...(lineItems?.length ? { lineItems } : {}),
          customerLocation
        })
      });
      const result = await response.json();
      if (!response.ok || !result.success || !result.bookingId) {
        return { success: false, message: result.error || 'Secure booking could not be created. Please retry.' };
      }
      setActiveBookingId(result.bookingId);
      return { success: true, bookingId: result.bookingId };
    } catch (error: any) {
      console.warn('Customer booking request failed:', error?.message || error);
      return { success: false, message: 'Secure booking service is unavailable. Please check your internet and retry.' };
    }
  };

  // Booking lifecycle and financial settlement are server-authoritative.
  // The client may update only non-financial display states; partner arrival,
  // start-OTP, completion, wallet credits and payouts remain fail-closed here.
  const updateBookingStatus = (
    bookingId: string,
    newStatus: BookingStatus,
    _otpProvided?: string
  ): { success: boolean; message?: string } => {
    const booking = bookings.find(item => item.id === bookingId);
    if (!booking) return { success: false, message: 'Booking not found.' };

    if (newStatus === 'technician_en_route' || newStatus === 'in_progress' || newStatus === 'completed') {
      return {
        success: false,
        message: 'This booking action requires the trusted server workflow. No booking status, wallet balance, or payout was changed.'
      };
    }

    setBookings(previous => previous.map(item =>
      item.id === bookingId ? { ...item, status: newStatus } : item
    ));
    return { success: true };
  };

  // Customer Management
  // Customer management must be populated from verified Firestore records, not demo profiles.
  const [customers, setCustomers] = useState<CustomerUser[]>([]);
  const [firestoreSyncStatus, setFirestoreSyncStatus] = useState({
    isConnected: false,
    lastSynced: 'Not checked',
    latencyMs: 0
  });

  const deleteCustomer = (_customerId: string) => {
    console.warn('Customer deletion requires trusted server-side admin authorization and an audit trail. No customer record was changed.');
  };

  const toggleCustomerStatus = (_customerId: string) => {
    console.warn('Customer suspension changes require trusted server-side admin authorization. No customer status changed.');
  };

  const reassignBookingTechnician = async (bookingId: string, technicianId: string): Promise<{ success: boolean; message?: string }> => {
    const firebaseUser = auth.currentUser;
    if (!firebaseUser || currentUser?.role !== 'admin' || firebaseUser.uid !== currentUser.uid) {
      return { success: false, message: 'Admin Firebase sign-in is required to assign a booking.' };
    }
    const selectedPartner = technicians.find(item => item.id === technicianId);
    if (!selectedPartner || !selectedPartner.isOnline || !selectedPartner.isVerified ||
        selectedPartner.approvalStatus !== 'approved' || selectedPartner.isSuspended) {
      return { success: false, message: 'Only an approved, verified and online Channel Partner can be assigned.' };
    }
    try {
      const token = await firebaseUser.getIdToken();
      const response = await fetch(`/api/admin/bookings/${encodeURIComponent(bookingId)}/assign`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${token}` },
        body: JSON.stringify({ partnerUid: technicianId })
      });
      const result = await response.json().catch(() => ({}));
      if (!response.ok || !result.success) {
        return { success: false, message: result.error || 'Booking could not be assigned securely.' };
      }
      setBookings(previous => previous.map(item => item.id === bookingId ? {
        ...item,
        status: 'assigned',
        technicianId,
        technicianName: String(result.partnerName || selectedPartner.name || ''),
        acceptedAt: String(result.assignedAt || new Date().toISOString())
      } : item));
      return { success: true, message: result.message || 'Verified Channel Partner assigned successfully.' };
    } catch (error) {
      console.error('Admin booking assignment failed:', error);
      return { success: false, message: 'Secure dispatch service is unavailable. Please retry.' };
    }
  };

  const deleteBooking = (_bookingId: string) => {
    console.warn('Booking deletion requires trusted server-side admin authorization and an audit trail. No booking was deleted.');
  };

  const toggleTechnicianSuspension = (_techId: string) => {
    console.warn('Partner suspension changes require trusted server-side admin authorization. No partner status changed.');
  };

  const updateTechnicianRating = (_techId: string, _newRating: number) => {
    console.warn('Partner ratings must be derived from verified customer reviews. No rating was changed.');
  };

  const disbursePayout = (payoutId: string) => {
    adminApprovePayout(payoutId);
  };

  const addCustomerReviewReply = (_bookingId: string, _reply: string) => {
    console.warn('Review replies require a trusted persisted review workflow. No reply was saved.');
  };

  const deleteReview = (_bookingId: string) => {
    console.warn('Review moderation requires trusted server-side admin authorization and an audit trail. No review was deleted.');
  };

  const triggerFirestoreSync = async () => {
    setFirestoreSyncStatus(prev => ({ ...prev, lastSynced: 'Checking Firestore...', latencyMs: 0 }));
    const startedAt = performance.now();
    const connected = await testFirestoreConnection();
    const latencyMs = Math.round(performance.now() - startedAt);
    setFirestoreSyncStatus({
      isConnected: connected,
      lastSynced: connected
        ? new Date().toLocaleTimeString('en-IN', { hour: '2-digit', minute: '2-digit', second: '2-digit' })
        : 'Connection failed or access denied',
      latencyMs: connected ? latencyMs : 0
    });
  };

  // Add Review
  const addReview = (bookingId: string, rating: number, comment: string, tags: string[]) => {
    const rev = {
      rating,
      comment,
      tags,
      createdAt: new Date().toISOString()
    };

    setBookings(prev =>
      prev.map(b => (b.id === bookingId ? { ...b, review: rev } : b))
    );
  };

  const updateBookingPaymentStatus = (bookingId: string, _status: PaymentStatus, _transactionRef?: string) => {
    console.warn('All payment-state changes require a verified server-side payment event. No payment state changed for booking:', bookingId);
  };

  return (
    <QuickFixContext.Provider
      value={{
        language,
        setLanguage,
        activeRole,
        setActiveRole,
        viewMode,
        setViewMode,
        showCodeInspector,
        setShowCodeInspector,
        showFirebaseConfig,
        setShowFirebaseConfig,
        showAuthModal,
        setShowAuthModal,
        showProfileDrawer,
        setShowProfileDrawer,
        currentUser,
        isAuthenticated,
        authenticateUser,
        authenticateFirebaseCustomer,
        authenticateVerifiedAdmin,
        registerNewPartner,
        signInExistingPartner,
        logoutUser,
        updateCustomerAddress,
        currentCity,
        setCurrentCity,
        services,
        selectedCategory,
        setSelectedCategory,
        customer,
        isCustomerLoggedIn,
        loginCustomer,
        registerCustomer,
        logoutCustomer,
        bookings,
        activeBookingId,
        setActiveBookingId,
        createBooking,
        submitCustomerBooking,
        updateBookingStatus,
        addReview,
        technicians,
        currentTechnician,
        isTechnicianLoggedIn,
        loginTechnician,
        registerTechnician,
        logoutTechnician,
        serviceZones,
        updatePartnerDutyStatus,
        toggleTechnicianOnline,
        validateAndSetTechnicianOnline,
        updateServiceZoneRadius,
        toggleServiceZoneActive,
        approveTechnicianKyc,
        rejectTechnicianKyc,
        approveTechnicianQualification,
        rejectTechnicianQualification,
        updateTechnicianCustomCommission,
        commissionSettings,
        updateCommissionSettings,
        adminPaymentConfig,
        updateAdminPaymentConfig,
        adminApprovePayout,
        adminHoldPayout,
        adminRejectPayout,
        confirmPayoutSettlementWebhook,
        adminIssueCustomerRefund,
        payouts,
        requestPayout,
        processPayout,
        disbursePayout,
        walletTransactions,
        topupTechnicianWallet,
        adminWalletBalance,
        customers,
        deleteCustomer,
        toggleCustomerStatus,
        reassignBookingTechnician,
        deleteBooking,
        toggleTechnicianSuspension,
        updateTechnicianRating,
        addCustomerReviewReply,
        deleteReview,
        updateBookingPaymentStatus,
        firestoreSyncStatus,
        triggerFirestoreSync
      }}
    >
      {children}
    </QuickFixContext.Provider>
  );
};

export const useQuickFix = () => {
  const context = useContext(QuickFixContext);
  if (!context) {
    throw new Error('useQuickFix must be used within a QuickFixProvider');
  }
  return context;
};
