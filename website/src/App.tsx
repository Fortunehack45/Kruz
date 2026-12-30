import React, { useEffect, useRef, useState } from 'react';
import { StickyTopBar } from './components/StickyTopBar';
import { HeroSection } from './components/HeroSection';
import { WaitlistSection } from './components/WaitlistSection';
import { FeaturePhoneSection } from './components/FeaturePhoneSection';
import { DarkStorySection } from './components/DarkStorySection';
import { BlogCommunitySection } from './components/BlogCommunitySection';
import { BlogIndexView, BlogPostView } from './components/BlogView';
import { HubDocumentPage } from './components/HubDocumentPage';
import {
  AboutUsPage,
  CareersPage,
  ContactPage,
  DownloadPage,
  NewsroomPage,
  SupportHubPage,
} from './components/BrandSupportPages';
import { YuboFooter } from './components/YuboFooter';
import { NavDrawer } from './components/YuboModals';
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

const LANGUAGE_STORAGE_KEY = 'kruz_selected_language';

type ActiveRoute =
  | { view: 'home' }
  | { view: 'blog-index' }
  | { view: 'blog-post'; articleId: string }
  | { view: 'page'; pageId: string; hubId?: HubId }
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

            {resolvedPage.kind === 'careers' && <CareersPage />}

            {resolvedPage.kind === 'contact-us' && <ContactPage />}

            {resolvedPage.kind === 'support-hub' && (
              <SupportHubPage
                activeTab={resolvedPage.pageId === 'faq' ? 'faq' : 'help-center'}
                onSelectPage={handleOpenPage}
              />
            )}
          </>
        )}
      </main>

      <YuboFooter
        language={language}
        isTranslating={isTranslating}
        onChangeLanguage={setLanguage}
        onSelectBlog={handleOpenBlogIndex}
        onSelectPage={handleOpenPage}
        onGoHome={handleGoHome}
      />

      <NavDrawer
        isOpen={navOpen}
        activePageId={route.view === 'page' ? route.pageId : undefined}
        onClose={() => setNavOpen(false)}
        onSelectBlog={handleOpenBlogIndex}
        onSelectPage={handleOpenPage}
        onOpenDownload={() => handleOpenDownload()}
        onOpenWaitlist={handleOpenWaitlist}
      />
    </div>
  );
}
