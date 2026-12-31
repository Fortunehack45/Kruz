import React, { Suspense, lazy, useEffect, useRef, useState } from 'react';
import { StickyTopBar } from './components/StickyTopBar';
import { HeroSection } from './components/HeroSection';
import { WaitlistSection } from './components/WaitlistSection';
import { FeaturePhoneSection } from './components/FeaturePhoneSection';
import { DarkStorySection } from './components/DarkStorySection';
import { BlogCommunitySection } from './components/BlogCommunitySection';
import { YuboFooter } from './components/YuboFooter';

const BlogIndexView = lazy(() => import('./components/BlogView').then((m) => ({ default: m.BlogIndexView })));
const BlogPostView = lazy(() => import('./components/BlogView').then((m) => ({ default: m.BlogPostView })));
const HubDocumentPage = lazy(() => import('./components/HubDocumentPage').then((m) => ({ default: m.HubDocumentPage })));
const AboutUsPage = lazy(() => import('./components/BrandSupportPages').then((m) => ({ default: m.AboutUsPage })));
const ContactPage = lazy(() => import('./components/BrandSupportPages').then((m) => ({ default: m.ContactPage })));
const DownloadPage = lazy(() => import('./components/BrandSupportPages').then((m) => ({ default: m.DownloadPage })));
const NewsroomPage = lazy(() => import('./components/BrandSupportPages').then((m) => ({ default: m.NewsroomPage })));
const SupportHubPage = lazy(() => import('./components/BrandSupportPages').then((m) => ({ default: m.SupportHubPage })));
const CareersPage = lazy(() => import('./components/CareersPage').then((m) => ({ default: m.CareersPage })));
const NavDrawer = lazy(() => import('./components/YuboModals').then((m) => ({ default: m.NavDrawer })));
import { BLOG_ARTICLES, SUPPORTED_LANGUAGES } from './data/yuboData';
import type { SupportedLanguage } from './data/yuboData';
import { getArticleById } from './data/yuboLogic';
import { DOCUMENT_PAGES, resolvePageRouteMeta } from './data/yuboPagesData';
import type { HubId } from './data/yuboPagesData';
import { createPageTranslatorController } from './utils/browserTranslator';
import { resolveActiveSection } from './utils/scrollChoreography';
import type { SectionKey } from './utils/scrollChoreography';
import { fetchPublishedBlogPosts, recordBlogView } from './services/kruzWebsiteApi';
import type { BlogArticle } from './data/yuboData';
import {
  DEFAULT_PAGE_META,
  PAGE_META_MAP,
  SITE_ORIGIN,
  resolveAbsoluteImageUrl,
  type PageMetaEntry,
} from './data/pageMeta';

function applyClientMeta(meta: PageMetaEntry) {
  if (typeof document === 'undefined') return;
  document.title = meta.title;
  const setMeta = (selector: string, attr: 'name' | 'property', key: string, content: string) => {
    let el = document.head.querySelector(selector) as HTMLMetaElement | null;
    if (!el) {
      el = document.createElement('meta');
      el.setAttribute(attr, key);
      document.head.appendChild(el);
    }
    el.setAttribute('content', content);
  };
  const fullUrl = `${SITE_ORIGIN}${meta.path.startsWith('/') ? meta.path : `/${meta.path}`}`;
  const imgUrl = resolveAbsoluteImageUrl(meta.image);
  setMeta('meta[name="description"]', 'name', 'description', meta.description);
  setMeta('meta[property="og:url"]', 'property', 'og:url', fullUrl);
  setMeta('meta[property="og:title"]', 'property', 'og:title', meta.title);
  setMeta('meta[property="og:description"]', 'property', 'og:description', meta.description);
  setMeta('meta[property="og:type"]', 'property', 'og:type', meta.type || 'website');
  setMeta('meta[property="og:image"]', 'property', 'og:image', imgUrl);
  setMeta('meta[property="og:image:secure_url"]', 'property', 'og:image:secure_url', imgUrl);
  setMeta('meta[property="og:image:alt"]', 'property', 'og:image:alt', meta.alt || meta.title);
  setMeta('meta[name="twitter:title"]', 'name', 'twitter:title', meta.title);
  setMeta('meta[name="twitter:description"]', 'name', 'twitter:description', meta.description);
  setMeta('meta[name="twitter:image"]', 'name', 'twitter:image', imgUrl);
  setMeta('meta[name="twitter:image:alt"]', 'name', 'twitter:image:alt', meta.alt || meta.title);
}

const LANGUAGE_STORAGE_KEY = 'kruz_selected_language';

type ActiveRoute =
  | { view: 'home' }
  | { view: 'blog-index' }
  | { view: 'blog-post'; articleId: string }
  | { view: 'page'; pageId: string; hubId?: HubId; roleSlug?: string }
  | { view: 'download'; platform?: 'ios' | 'android' };

const PATH_PAGE_ALIASES: Record<string, { pageId: string; hubId?: HubId }> = {
  terms: { pageId: 'terms', hubId: 'legal' },
  'terms-of-service': { pageId: 'terms', hubId: 'legal' },
  'terms-and-conditions': { pageId: 'terms', hubId: 'legal' },
  privacy: { pageId: 'privacy-policy', hubId: 'privacy-hub' },
  'privacy-policy': { pageId: 'privacy-policy', hubId: 'privacy-hub' },
  cookies: { pageId: 'cookies-policy', hubId: 'privacy-hub' },
  'cookies-policy': { pageId: 'cookies-policy', hubId: 'privacy-hub' },
  legal: { pageId: 'legal-notice', hubId: 'legal' },
  'legal-notice': { pageId: 'legal-notice', hubId: 'legal' },
  'law-enforcement': { pageId: 'law-enforcement', hubId: 'legal' },
  guidelines: { pageId: 'community-guidelines' },
  'community-guidelines': { pageId: 'community-guidelines' },
  safety: { pageId: 'our-approach', hubId: 'safety-hub' },
  about: { pageId: 'about-us' },
  'about-us': { pageId: 'about-us' },
  contact: { pageId: 'contact-us' },
  'contact-us': { pageId: 'contact-us' },
  support: { pageId: 'help-center', hubId: 'support' },
  'help-center': { pageId: 'help-center', hubId: 'support' },
  faq: { pageId: 'faq', hubId: 'support' },
  careers: { pageId: 'careers' },
  career: { pageId: 'careers' },
  'career-page': { pageId: 'careers' },
  'careers-page': { pageId: 'careers' },
  jobs: { pageId: 'careers' },
  'open-roles': { pageId: 'careers' },
  newsroom: { pageId: 'newsroom' },
};

function readRouteFromLocation(): ActiveRoute {
  if (typeof window === 'undefined') return { view: 'home' };
  const rawPath = window.location.pathname.replace(/^\/+|\/+$/g, '').toLowerCase();
  if (!rawPath) return { view: 'home' };
  if (rawPath === 'blog') return { view: 'blog-index' };
  if (rawPath.startsWith('blog/')) {
    const slug = decodeURIComponent(rawPath.slice(5)).trim();
    return slug ? { view: 'blog-post', articleId: slug } : { view: 'blog-index' };
  }
  if (rawPath === 'careers') return { view: 'page', pageId: 'careers' };
  if (rawPath.startsWith('careers/')) {
    const roleSlug = decodeURIComponent(rawPath.slice(8)).trim();
    return { view: 'page', pageId: 'careers', roleSlug: roleSlug || undefined };
  }
  if (rawPath.startsWith('career-page/')) {
    const roleSlug = decodeURIComponent(rawPath.slice(12)).trim();
    return { view: 'page', pageId: 'careers', roleSlug: roleSlug || undefined };
  }
  if (rawPath.startsWith('jobs/')) {
    const roleSlug = decodeURIComponent(rawPath.slice(5)).trim();
    return { view: 'page', pageId: 'careers', roleSlug: roleSlug || undefined };
  }
  if (rawPath === 'download') return { view: 'download' };
  if (rawPath === 'download/ios') return { view: 'download', platform: 'ios' };
  if (rawPath === 'download/android') return { view: 'download', platform: 'android' };

  const alias = PATH_PAGE_ALIASES[rawPath];
  if (alias) return { view: 'page', pageId: alias.pageId, hubId: alias.hubId };
  if (DOCUMENT_PAGES[rawPath]) {
    const meta = resolvePageRouteMeta(rawPath);
    return { view: 'page', pageId: meta.pageId, hubId: meta.hubId ?? undefined };
  }
  return { view: 'home' };
}

function routeToPath(next: ActiveRoute): string {
  if (next.view === 'home') return '/';
  if (next.view === 'blog-index') return '/blog';
  if (next.view === 'blog-post') return `/blog/${encodeURIComponent(next.articleId)}`;
  if (next.view === 'download') return next.platform ? `/download/${next.platform}` : '/download';
  if (next.pageId === 'careers' && next.roleSlug) return `/careers/${encodeURIComponent(next.roleSlug)}`;
  if (next.pageId === 'privacy-policy') return '/privacy';
  if (next.pageId === 'cookies-policy') return '/cookies';
  return `/${next.pageId}`;
}

function readInitialLanguage(): SupportedLanguage {
  if (typeof window === 'undefined') return 'English';
  try {
    const saved = window.localStorage.getItem(LANGUAGE_STORAGE_KEY);
    if (saved && SUPPORTED_LANGUAGES.includes(saved as SupportedLanguage)) {
      return saved as SupportedLanguage;
    }
  } catch {
    // Ignore storage access errors
  }
  return 'English';
}

export default function App() {
  const [route, setRoute] = useState<ActiveRoute>(readRouteFromLocation);
  const [navOpen, setNavOpen] = useState(false);

  const navigate = (next: ActiveRoute, replace = false) => {
    setRoute(next);
    if (typeof window !== 'undefined') {
      const targetPath = routeToPath(next);
      if (window.location.pathname !== targetPath) {
        if (replace) window.history.replaceState(null, '', targetPath);
        else window.history.pushState(null, '', targetPath);
      }
    }
  };

  useEffect(() => {
    if (typeof window === 'undefined') return;
    const onPopState = () => {
      setRoute(readRouteFromLocation());
    };
    window.addEventListener('popstate', onPopState);
    return () => window.removeEventListener('popstate', onPopState);
  }, []);
  const [language, setLanguage] = useState<SupportedLanguage>(readInitialLanguage);
  const [isTranslating, setIsTranslating] = useState(false);
  const [activeSection, setActiveSection] = useState<SectionKey>('hero');
  const [blogArticles, setBlogArticles] = useState<BlogArticle[]>(BLOG_ARTICLES);

  const translatorRef = useRef<ReturnType<typeof createPageTranslatorController> | null>(
    null
  );

  useEffect(() => {
    let cancelled = false;
    void fetchPublishedBlogPosts().then((livePosts) => {
      if (!cancelled && livePosts && livePosts.length > 0) {
        setBlogArticles(livePosts);
      }
    });
    return () => {
      cancelled = true;
    };
  }, []);

  useEffect(() => {
    const controller = createPageTranslatorController();
    translatorRef.current = controller;
    return () => {
      controller.destroy();
      translatorRef.current = null;
    };
  }, []);

  useEffect(() => {
    try {
      window.localStorage.setItem(LANGUAGE_STORAGE_KEY, language);
    } catch {
      // Ignore storage access errors
    }

    const controller = translatorRef.current;
    if (!controller) return;

    void controller.applyLanguage(language, (status) => {
      setIsTranslating(status.translating);
    });
  }, [language, route]);

  useEffect(() => {
    if (route.view !== 'home') {
      setActiveSection('hero');
      return;
    }

    const sectionIds: { key: SectionKey; id: string }[] = [
      { key: 'hero', id: 'hero' },
      { key: 'waitlist', id: 'waitlist' },
      { key: 'features', id: 'second-section-yubo' },
      { key: 'boring', id: 'boring' },
      { key: 'community', id: 'community' },
      { key: 'blog', id: 'blog' },
      { key: 'footer', id: 'footer' },
    ];

    let rafId = 0;
    const syncActiveSection = () => {
      rafId = 0;
      const bounds = sectionIds
        .map(({ key, id }) => {
          const el = document.getElementById(id);
          if (!el) return null;
          const top = el.getBoundingClientRect().top + window.scrollY;
          return { key, top };
        })
        .filter((b): b is { key: SectionKey; top: number } => b !== null);

      setActiveSection(resolveActiveSection(window.scrollY, bounds, 64));
    };

    const onScroll = () => {
      if (!rafId) {
        rafId = window.requestAnimationFrame(syncActiveSection);
      }
    };

    syncActiveSection();
    window.addEventListener('scroll', onScroll, { passive: true });
    window.addEventListener('resize', onScroll, { passive: true });
    return () => {
      if (rafId) window.cancelAnimationFrame(rafId);
      window.removeEventListener('scroll', onScroll);
      window.removeEventListener('resize', onScroll);
    };
  }, [route.view]);

  const scrollToTop = () => {
    window.scrollTo({ top: 0, behavior: 'auto' });
  };

  const handleOpenDownload = (platform?: 'ios' | 'android') => {
    navigate({ view: 'download', platform });
    scrollToTop();
  };

  const handleGoHome = () => {
    navigate({ view: 'home' });
    scrollToTop();
  };

  const handleOpenBlogIndex = () => {
    navigate({ view: 'blog-index' });
    scrollToTop();
  };

  const handleOpenArticle = (articleId: string) => {
    navigate({ view: 'blog-post', articleId });
    void recordBlogView(articleId);
    scrollToTop();
  };

  const handleOpenWaitlist = () => {
    const scrollToWaitlist = () => {
      const el = document.getElementById('waitlist');
      if (el) el.scrollIntoView({ behavior: 'smooth', block: 'start' });
    };
    if (route.view !== 'home') {
      navigate({ view: 'home' });
      window.setTimeout(scrollToWaitlist, 120);
    } else {
      scrollToWaitlist();
    }
  };

  const handleOpenPage = (pageId: string, hubId?: HubId) => {
    navigate({ view: 'page', pageId, hubId });
    scrollToTop();
  };

  const currentArticle =
    route.view === 'blog-post'
      ? getArticleById(blogArticles, route.articleId) ?? blogArticles[0]
      : null;

  const resolvedPage =
    route.view === 'page'
      ? resolvePageRouteMeta(route.pageId, route.hubId)
      : null;

  useEffect(() => {
    if (route.view === 'home') {
      applyClientMeta(DEFAULT_PAGE_META);
      return;
    }
    if (route.view === 'blog-index') {
      applyClientMeta(PAGE_META_MAP.blog);
      return;
    }
    if (route.view === 'blog-post' && currentArticle) {
      applyClientMeta({
        title: `${currentArticle.title} — Kruz Blog`,
        description: currentArticle.excerpt || PAGE_META_MAP.blog.description,
        path: `/blog/${encodeURIComponent(currentArticle.slug || currentArticle.id)}`,
        image:
          currentArticle.image && /^https?:\/\//i.test(currentArticle.image)
            ? currentArticle.image
            : PAGE_META_MAP.blog.image,
        alt: currentArticle.title,
        type: 'article',
      });
      return;
    }
    if (route.view === 'download') {
      if (route.platform === 'ios') applyClientMeta(PAGE_META_MAP['download-ios']);
      else if (route.platform === 'android') applyClientMeta(PAGE_META_MAP['download-android']);
      else applyClientMeta(PAGE_META_MAP.download);
      return;
    }
    if (route.view === 'page' && resolvedPage) {
      const meta = PAGE_META_MAP[resolvedPage.pageId] || DEFAULT_PAGE_META;
      applyClientMeta(meta);
    }
  }, [route, currentArticle, resolvedPage]);

  return (
    <div className="min-h-screen w-full overflow-x-clip bg-[#0C0C0E]">
      <StickyTopBar
        activeSection={activeSection}
        isSubView={route.view !== 'home'}
        onOpenNav={() => setNavOpen(true)}
        onOpenDownload={handleOpenDownload}
        onGoHome={handleGoHome}
      />

      <main>
        <Suspense fallback={<div className="min-h-[60vh] bg-[#0C0C0E]" aria-hidden="true" />}>
        {route.view === 'home' && (
          <>
            <HeroSection onOpenDownload={handleOpenDownload} onOpenWaitlist={handleOpenWaitlist} />
            <WaitlistSection />
            <FeaturePhoneSection onOpenDownload={handleOpenDownload} />
            <DarkStorySection onOpenDownload={handleOpenDownload} />
            <BlogCommunitySection
              articles={blogArticles}
              onOpenArticle={handleOpenArticle}
              onOpenBlogIndex={handleOpenBlogIndex}
            />
          </>
        )}

        {route.view === 'blog-index' && (
          <BlogIndexView
            articles={blogArticles}
            onSelectArticle={handleOpenArticle}
            onGoHome={handleGoHome}
          />
        )}

        {route.view === 'blog-post' && currentArticle && (
          <BlogPostView
            article={currentArticle}
            allArticles={blogArticles}
            onSelectArticle={handleOpenArticle}
            onOpenBlogIndex={handleOpenBlogIndex}
            onGoHome={handleGoHome}
          />
        )}

        {route.view === 'download' && (
          <DownloadPage
            initialPlatform={route.platform}
            onGoHome={handleGoHome}
            onOpenWaitlist={handleOpenWaitlist}
          />
        )}

        {route.view === 'page' && resolvedPage && (
          <>
            {resolvedPage.kind === 'document' && (
              <HubDocumentPage
                pageId={resolvedPage.pageId}
                hubId={resolvedPage.hubId}
                onSelectPage={handleOpenPage}
              />
            )}

            {resolvedPage.kind === 'about-us' && (
              <AboutUsPage
                onSelectPage={handleOpenPage}
                onOpenDownload={() => handleOpenDownload()}
              />
            )}

            {resolvedPage.kind === 'newsroom' && (
              <NewsroomPage
                onOpenArticle={handleOpenArticle}
                onSelectPage={(id) => handleOpenPage(id)}
              />
            )}

            {resolvedPage.kind === 'careers' && (
              <CareersPage
                initialRoleSlug={route.view === 'page' ? route.roleSlug : undefined}
                onSelectRoleSlug={(slug) => {
                  const targetPath = slug ? `/careers/${encodeURIComponent(slug)}` : '/careers';
                  if (typeof window !== 'undefined' && window.location.pathname !== targetPath) {
                    window.history.replaceState(null, '', targetPath);
                  }
                }}
              />
            )}

            {resolvedPage.kind === 'contact-us' && <ContactPage />}

            {resolvedPage.kind === 'support-hub' && (
              <SupportHubPage
                activeTab={resolvedPage.pageId === 'faq' ? 'faq' : 'help-center'}
                onSelectPage={handleOpenPage}
              />
            )}
          </>
        )}
        </Suspense>
      </main>

      <YuboFooter
        language={language}
        isTranslating={isTranslating}
        onChangeLanguage={setLanguage}
        onSelectBlog={handleOpenBlogIndex}
        onSelectPage={handleOpenPage}
        onGoHome={handleGoHome}
      />

      {navOpen && (
        <Suspense fallback={null}>
          <NavDrawer
            isOpen={navOpen}
            activePageId={route.view === 'page' ? route.pageId : undefined}
            onClose={() => setNavOpen(false)}
            onSelectBlog={handleOpenBlogIndex}
            onSelectPage={handleOpenPage}
            onOpenDownload={() => handleOpenDownload()}
            onOpenWaitlist={handleOpenWaitlist}
          />
        </Suspense>
      )}
    </div>
  );
}
