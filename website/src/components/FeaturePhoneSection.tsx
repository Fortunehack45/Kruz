import React, { Suspense, lazy } from 'react';
import { AppleIcon, GooglePlayColorIcon } from './YuboGraphics';
import { useScrollReveal } from '../utils/useScrollReveal';

const AppPhonePreview = lazy(() =>
  import('./AppPhonePreview').then((m) => ({ default: m.AppPhonePreview })),
);

interface FeaturePhoneSectionProps {
  onOpenDownload: (platform?: 'ios' | 'android') => void;
}

export function FeaturePhoneSection({ onOpenDownload }: FeaturePhoneSectionProps) {
  const { ref, isVisible } = useScrollReveal<HTMLElement>(0.15);

  return (
    <section
      id="second-section-yubo"
      ref={ref}
      className="relative w-full bg-[#0C0C0E] text-white py-20 sm:py-28 lg:py-32 px-6 sm:px-10 overflow-hidden"
    >
      <div className="max-w-[1140px] mx-auto grid grid-cols-1 lg:grid-cols-12 gap-14 lg:gap-10 items-center">
        {/* Left Column: POST. SPACE. EARN. + Store Badges */}
        <div
          className={`lg:col-span-6 flex flex-col items-start yubo-reveal ${
            isVisible ? 'is-visible' : ''
          }`}
        >
          <h2 className="font-yubo-display text-[#FF5A36] text-[56px] sm:text-[74px] lg:text-[86px] leading-[0.88] tracking-[-0.03em]">
            <span className="block">Campus.</span>
            <span className="block">Spark.</span>
            <span className="block">Play.</span>
          </h2>
          <p className="mt-6 text-white/75 text-[16px] sm:text-[18px] font-medium leading-[1.42] max-w-[440px]">
            From 2 AM audio Spaces and Mask Mode gist to Secret Crush matches,
            AR camera lenses, and real-time Chess inside group chats.
          </p>

          <div className="mt-9 sm:mt-11 flex flex-wrap items-center gap-4">
            <button
              type="button"
              onClick={() => onOpenDownload('ios')}
              className="flex items-center gap-3 bg-[#0C0C0E] text-white border border-white/40 hover:border-[#FF5A36] hover:bg-white/5 rounded-xl px-5 py-2.5 transition-all duration-300 cursor-pointer"
              aria-label="App Store — Coming soon"
            >
              <AppleIcon className="w-7 h-7 shrink-0" />
              <div className="text-left leading-tight">
                <div className="text-[10px] font-semibold uppercase tracking-wider text-[#FF5A36]">
                  Coming soon on
                </div>
                <div className="text-[18px] font-bold tracking-tight -mt-0.5">
                  App Store
                </div>
              </div>
            </button>

            <button
              type="button"
              onClick={() => onOpenDownload('android')}
              className="flex items-center gap-3 bg-[#0C0C0E] text-white border border-white/40 hover:border-[#FF5A36] hover:bg-white/5 rounded-xl px-5 py-2.5 transition-all duration-300 cursor-pointer"
              aria-label="Google Play — Coming soon"
            >
              <GooglePlayColorIcon className="w-6 h-6 shrink-0" />
              <div className="text-left leading-tight">
                <div className="text-[10px] font-semibold uppercase tracking-wider text-[#FF5A36]">
                  Coming soon on
                </div>
                <div className="text-[18px] font-bold tracking-tight -mt-0.5">
                  Google Play
                </div>
              </div>
            </button>
          </div>
        </div>

        {/* Right Column: Live Interactive Kruz Web App Replica Inside Smartphone Frame */}
        <div
          className={`lg:col-span-6 flex justify-center yubo-reveal ${
            isVisible ? 'is-visible' : ''
          }`}
          style={{ transitionDelay: '120ms' }}
        >
          <div className="relative w-[312px] sm:w-[336px] h-[640px] sm:h-[678px] rounded-[50px] bg-[#151518] p-[11px] shadow-[0_32px_90px_rgba(0,0,0,0.85)] ring-1 ring-white/20">
            {/* Inner Phone Screen */}
            <div className="w-full h-full rounded-[40px] bg-[#0C0C0E] text-white overflow-hidden flex flex-col relative">
              {/* iOS Status Bar */}
              <div className="px-6 pt-3 pb-1.5 flex items-center justify-between text-[11px] font-semibold text-white shrink-0 bg-[#0C0C0E]">
                <span>9:41</span>
                <div className="w-20 h-4.5 rounded-full bg-black/90" aria-hidden="true" />
                <div className="flex items-center gap-1.5" aria-hidden="true">
                  <div className="flex items-end gap-[1.5px] h-2.5">
                    <span className="w-[2.5px] h-1 bg-white rounded-full" />
                    <span className="w-[2.5px] h-1.5 bg-white rounded-full" />
                    <span className="w-[2.5px] h-2 bg-white rounded-full" />
                    <span className="w-[2.5px] h-2.5 bg-white rounded-full" />
                  </div>
                  <div className="w-5 h-2.5 border border-white/70 rounded-[3px] p-[1px] flex items-center">
                    <div className="w-full h-full bg-white rounded-[1px]" />
                  </div>
                </div>
              </div>

              {/* Actual Kruz Web App UI (Demo Data) — lazy loaded on scroll */}
              {isVisible ? (
                <Suspense fallback={<div className="flex-1 bg-[#0C0C0E]" aria-hidden="true" />}>
                  <AppPhonePreview />
                </Suspense>
              ) : (
                <div className="flex-1 bg-[#0C0C0E]" aria-hidden="true" />
              )}

              {/* Home indicator bar */}
              <div className="pb-2 pt-0.5 flex justify-center shrink-0 bg-[#0C0C0E]" aria-hidden="true">
                <div className="w-28 h-1 rounded-full bg-white/80" />
              </div>
            </div>
          </div>
        </div>
      </div>
    </section>
  );
}
