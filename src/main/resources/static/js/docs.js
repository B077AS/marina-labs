/**
 * API Documentation page
 * Code tabs, copy-to-clipboard, scrollspy, mobile sidebar, and a small
 * regex-based syntax highlighter for the curated code samples on this page.
 */

document.addEventListener('DOMContentLoaded', function () {
    initDocsSyntaxHighlight();
    initDocsTabs();
    initDocsCopyButtons();
    initDocsScrollspy();
    initDocsSidebarToggle();
    initDocsSmoothScroll();
});

/* ============================================ */
/* IN-PAGE NAVIGATION */
/* ============================================ */

/**
 * The site's global smooth-scroll (main.js) scrolls `window`, but this app's actual
 * scroll container is <main> (html/body are non-scrolling, see base.css), so its
 * preventDefault() silently swallows every anchor click on this page. scrollIntoView()
 * scrolls whatever the real scrolling ancestor is, so it works regardless.
 */
function initDocsSmoothScroll() {
    document.querySelectorAll('.docs-shell a[href^="#"]').forEach(function (link) {
        link.addEventListener('click', function (e) {
            const href = link.getAttribute('href');
            if (!href || href.length < 2) return;

            const target = document.querySelector(href);
            if (!target) return;

            e.preventDefault();
            target.scrollIntoView({ behavior: 'smooth', block: 'start' });

            if (window.history && window.history.pushState) {
                window.history.pushState(null, '', href);
            }
        });
    });
}

/* ============================================ */
/* CODE TABS */
/* ============================================ */

function initDocsTabs() {
    document.querySelectorAll('.docs-tab-btn').forEach(function (btn) {
        btn.addEventListener('click', function () {
            const group = btn.closest('.docs-code-tabs');
            if (!group) return;

            const tab = btn.getAttribute('data-tab');

            group.querySelectorAll('.docs-tab-btn').forEach(function (b) {
                b.classList.toggle('active', b === btn);
            });
            group.querySelectorAll('.docs-tab-panel').forEach(function (panel) {
                panel.classList.toggle('active', panel.getAttribute('data-tab') === tab);
            });
        });
    });
}

/* ============================================ */
/* COPY TO CLIPBOARD */
/* ============================================ */

function initDocsCopyButtons() {
    document.querySelectorAll('.docs-copy-btn').forEach(function (btn) {
        btn.addEventListener('click', function () {
            const container = btn.closest('.docs-code-block, .docs-code-tabs');
            if (!container) return;

            const codeEl = container.classList.contains('docs-code-tabs')
                ? container.querySelector('.docs-tab-panel.active code')
                : container.querySelector('pre code');

            if (!codeEl) return;

            navigator.clipboard.writeText(codeEl.textContent).then(function () {
                const icon = btn.querySelector('i');
                btn.classList.add('copied');
                icon.classList.remove('mdi-content-copy');
                icon.classList.add('mdi-check');

                setTimeout(function () {
                    btn.classList.remove('copied');
                    icon.classList.remove('mdi-check');
                    icon.classList.add('mdi-content-copy');
                }, 1500);
            }).catch(function () {
                /* clipboard unavailable, silently ignore */
            });
        });
    });
}

/* ============================================ */
/* SCROLLSPY */
/* ============================================ */

function initDocsScrollspy() {
    const links = Array.from(document.querySelectorAll('.docs-nav-link[href^="#"]'));
    if (!links.length) return;

    const sections = links
        .map(function (link) { return document.getElementById(link.getAttribute('href').slice(1)); })
        .filter(Boolean);

    if (!sections.length) return;

    function setActive(id) {
        links.forEach(function (link) {
            link.classList.toggle('active', link.getAttribute('href') === '#' + id);
        });
    }

    const observer = new IntersectionObserver(function (entries) {
        const visible = entries
            .filter(function (e) { return e.isIntersecting; })
            .sort(function (a, b) { return a.boundingClientRect.top - b.boundingClientRect.top; });

        if (visible.length > 0) {
            setActive(visible[0].target.id);
        }
    }, {
        rootMargin: '-100px 0px -70% 0px',
        threshold: 0
    });

    sections.forEach(function (section) { observer.observe(section); });
    setActive(sections[0].id);
}

/* ============================================ */
/* MOBILE SIDEBAR */
/* ============================================ */

function initDocsSidebarToggle() {
    const toggle = document.getElementById('docsMenuToggle');
    const sidebar = document.getElementById('docsSidebar');
    const backdrop = document.getElementById('docsBackdrop');
    const closeBtn = document.getElementById('docsSidebarClose');

    if (!toggle || !sidebar || !backdrop) return;

    function close() {
        sidebar.classList.remove('open');
        backdrop.classList.remove('show');
        toggle.setAttribute('aria-expanded', 'false');
    }

    function open() {
        sidebar.classList.add('open');
        backdrop.classList.add('show');
        toggle.setAttribute('aria-expanded', 'true');
    }

    toggle.addEventListener('click', function () {
        sidebar.classList.contains('open') ? close() : open();
    });

    closeBtn?.addEventListener('click', close);
    backdrop.addEventListener('click', close);

    sidebar.querySelectorAll('.docs-nav-link').forEach(function (link) {
        link.addEventListener('click', close);
    });
}

/* ============================================ */
/* SYNTAX HIGHLIGHTING */
/* ============================================ */

const DOCS_KEYWORDS = {
    javascript: ['const', 'let', 'var', 'async', 'await', 'function', 'return', 'new', 'import', 'from', 'if', 'else', 'for', 'of', 'in', 'true', 'false', 'null', 'undefined'],
    python: ['import', 'from', 'with', 'as', 'open', 'def', 'return', 'if', 'else', 'for', 'in', 'True', 'False', 'None'],
    java: ['new', 'return', 'import', 'public', 'private', 'static', 'final', 'void', 'class', 'try', 'catch', 'throws']
};

function initDocsSyntaxHighlight() {
    document.querySelectorAll('.docs-content code[data-lang]').forEach(function (block) {
        const lang = block.getAttribute('data-lang');
        const escaped = docsEscapeHtml(block.textContent);
        let html;

        if (lang === 'json') {
            html = docsHighlightJson(escaped);
        } else if (lang === 'bash') {
            html = docsHighlightBash(escaped);
        } else {
            html = docsHighlightGeneric(escaped, lang);
        }

        block.innerHTML = html;
    });
}

function docsEscapeHtml(str) {
    return str.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
}

function docsHighlightJson(escaped) {
    const pattern = /("(?:[^"\\]|\\.)*")(\s*:)?|\b(true|false|null)\b|(-?\d+(?:\.\d+)?(?:[eE][+-]?\d+)?)/g;

    return escaped.replace(pattern, function (match, str, colon, boolNull, num) {
        if (str) {
            const cls = colon ? 'tok-key' : 'tok-string';
            return '<span class="' + cls + '">' + str + '</span>' + (colon || '');
        }
        if (boolNull) {
            const cls = boolNull === 'null' ? 'tok-null' : 'tok-boolean';
            return '<span class="' + cls + '">' + boolNull + '</span>';
        }
        if (num) {
            return '<span class="tok-number">' + num + '</span>';
        }
        return match;
    });
}

function docsHighlightBash(escaped) {
    const pattern = /(^#.*$)|("(?:[^"\\]|\\.)*")|(\s-{1,2}[A-Za-z][\w-]*)/gm;

    let result = escaped.replace(pattern, function (match, comment, str, flag) {
        if (comment) return '<span class="tok-comment">' + comment + '</span>';
        if (str) return '<span class="tok-string">' + str + '</span>';
        if (flag) return ' <span class="tok-flag">' + flag.trim() + '</span>';
        return match;
    });

    result = result.replace(/(^|\n)(curl)\b/g, '$1<span class="tok-keyword">$2</span>');
    return result;
}

function docsHighlightGeneric(escaped, lang) {
    const keywords = DOCS_KEYWORDS[lang] || [];
    const pattern = /(\/\/.*$|#.*$)|('(?:[^'\\]|\\.)*'|"(?:[^"\\]|\\.)*"|`(?:[^`\\]|\\.)*`)|(\b\d+(?:\.\d+)?\b)/gm;

    let result = escaped.replace(pattern, function (match, comment, str, num) {
        if (comment) return '<span class="tok-comment">' + comment + '</span>';
        if (str) return '<span class="tok-string">' + str + '</span>';
        if (num) return '<span class="tok-number">' + num + '</span>';
        return match;
    });

    if (keywords.length) {
        const keywordPattern = new RegExp('\\b(' + keywords.join('|') + ')\\b', 'g');
        result = result.split(/(<span[^>]*>[\s\S]*?<\/span>)/g).map(function (part) {
            if (part.indexOf('<span') === 0) return part;
            return part.replace(keywordPattern, '<span class="tok-keyword">$1</span>');
        }).join('');
    }

    return result;
}
