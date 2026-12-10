import React from 'react';
import { Code2, Flame, Lock, LogIn } from 'lucide-react';
import { useQuickFix } from '../context/QuickFixContext';

interface AndroidFrameProps {
  children: React.ReactNode;
}

/**
 * Production web shell: render the same role experience as a full responsive app,
 * not inside a decorative phone mockup or developer simulator frame.
 */
export const AndroidFrame: React.FC<AndroidFrameProps> = ({ children }) => {
  const {
    language,
    setLanguage,
    activeRole,
    setActiveRole,
    setShowCodeInspector,
    setShowFirebaseConfig,
    setShowAuthModal,
    setShowProfileDrawer,
    currentUser,
    isAuthenticated
  } = useQuickFix();

  const handleRoleSwitch = (role: 'customer' | 'technician' | 'admin') => {
    setActiveRole(role);
  };

  return (
    <div className="min-h-screen min-h-[100dvh] bg-slate-50 text-slate-900 flex flex-col font-sans">
      <header className="sticky top-0 z-50 border-b border-slate-200 bg-white/95 px-3 py-2 shadow-sm backdrop-blur-md sm:px-5">
        <div className="mx-auto flex w-full max-w-7xl flex-wrap items-center justify-between gap-2">
          <div className="flex min-w-0 items-center gap-2">
            <div className="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl bg-blue-700 text-sm font-extrabold text-white shadow-sm">K</div>
            <div className="min-w-0">
              <div className="truncate text-sm font-extrabold tracking-tight text-slate-900">KamXApp</div>
              <div className="hidden text-[10px] text-slate-500 sm:block">हर काम का एक समाधान</div>
            </div>
          </div>

          <nav aria-label={language === 'hi' ? 'ऐप सेक्शन' : 'App sections'} className="order-3 flex w-full items-center gap-1 overflow-x-auto rounded-xl bg-slate-100 p-1 sm:order-none sm:w-auto">
            <button
              type="button"
              onClick={() => handleRoleSwitch('customer')}
              aria-current={activeRole === 'customer' ? 'page' : undefined}
              className={`shrink-0 rounded-lg px-3 py-2 text-xs font-semibold transition-colors sm:px-4 ${activeRole === 'customer' ? 'bg-blue-700 text-white shadow-sm' : 'text-slate-600 hover:bg-white hover:text-slate-900'}`}
            >
              {language === 'hi' ? 'ग्राहक' : 'Customer'}
            </button>
            <button
              type="button"
              onClick={() => handleRoleSwitch('technician')}
              aria-current={activeRole === 'technician' ? 'page' : undefined}
              className={`shrink-0 rounded-lg px-3 py-2 text-xs font-semibold transition-colors sm:px-4 ${activeRole === 'technician' ? 'bg-blue-700 text-white shadow-sm' : 'text-slate-600 hover:bg-white hover:text-slate-900'}`}
            >
              {language === 'hi' ? 'चैनल पार्टनर' : 'Channel Partner'}
            </button>
            <button
              type="button"
              onClick={() => handleRoleSwitch('admin')}
              aria-current={activeRole === 'admin' ? 'page' : undefined}
              className={`flex shrink-0 items-center gap-1.5 rounded-lg px-3 py-2 text-xs font-semibold transition-colors sm:px-4 ${activeRole === 'admin' ? 'bg-blue-700 text-white shadow-sm' : 'text-slate-600 hover:bg-white hover:text-slate-900'}`}
            >
              <Lock className="h-3 w-3" />
              {currentUser?.role === 'admin'
                ? (language === 'hi' ? 'एडमिन HQ' : 'Admin HQ')
                : (language === 'hi' ? 'एडमिन' : 'Admin')}
            </button>
          </nav>

          <div className="ml-auto flex shrink-0 items-center gap-1.5 sm:ml-0 sm:gap-2">
            <button
              type="button"
              onClick={() => setLanguage(language === 'hi' ? 'en' : 'hi')}
              className="rounded-lg border border-slate-200 bg-white px-2.5 py-2 text-xs font-bold text-slate-700 hover:bg-slate-50"
              aria-label={language === 'hi' ? 'Switch app to English' : 'ऐप की भाषा हिंदी करें'}
            >
              {language === 'hi' ? 'हिंदी' : 'English'}
            </button>

            {isAuthenticated && currentUser ? (
              <button
                type="button"
                onClick={() => setShowProfileDrawer(true)}
                className="flex max-w-[145px] items-center gap-2 rounded-lg border border-slate-200 bg-white px-2.5 py-2 text-xs font-semibold text-slate-700 hover:bg-slate-50"
                title={language === 'hi' ? 'प्रोफ़ाइल देखें' : 'View profile'}
              >
                <span className="flex h-6 w-6 shrink-0 items-center justify-center rounded-full bg-blue-700 text-[10px] font-bold text-white">
                  {currentUser.displayName.charAt(0)}
                </span>
                <span className="truncate">{currentUser.displayName.split(' ')[0]}</span>
              </button>
            ) : (
              <button
                type="button"
                onClick={() => setShowAuthModal(true)}
                className="flex items-center gap-1.5 rounded-lg bg-blue-700 px-3 py-2 text-xs font-bold text-white shadow-sm hover:bg-blue-800"
              >
                <LogIn className="h-3.5 w-3.5" />
                <span>{language === 'hi' ? 'लॉगिन' : 'Sign in'}</span>
              </button>
            )}
          </div>

          {import.meta.env.DEV && (
            <div className="order-4 flex w-full items-center justify-end gap-2 border-t border-slate-100 pt-2">
              <button
                type="button"
                onClick={() => setShowFirebaseConfig(true)}
                className="flex items-center gap-1 rounded-md px-2 py-1.5 text-[11px] font-semibold text-amber-700 hover:bg-amber-50"
              >
                <Flame className="h-3.5 w-3.5" />
                Firebase Setup
              </button>
              <button
                type="button"
                onClick={() => setShowCodeInspector(true)}
                className="flex items-center gap-1 rounded-md px-2 py-1.5 text-[11px] font-semibold text-emerald-700 hover:bg-emerald-50"
              >
                <Code2 className="h-3.5 w-3.5" />
                Kotlin / Compose
              </button>
            </div>
          )}
        </div>
      </header>

      <main className="flex min-h-0 flex-1 flex-col">
        <div className="mx-auto flex min-h-0 w-full max-w-7xl flex-1 flex-col bg-white shadow-sm sm:border-x sm:border-slate-100">
          {children}
        </div>
      </main>
    </div>
  );
};
