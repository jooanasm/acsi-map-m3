(function () {
    var STORAGE_KEY = 'map-theme';

    function getSavedTheme() {
        try {
            var saved = localStorage.getItem(STORAGE_KEY);
            if (saved === 'dark' || saved === 'light') return saved;
        } catch (e) {}
        return 'light';
    }

    function applyTheme(theme) {
        document.documentElement.setAttribute('data-theme', theme);
        try {
            localStorage.setItem(STORAGE_KEY, theme);
        } catch (e) {}
        updateButtons(theme);
    }

    function iconSvg(theme) {
        if (theme === 'dark') {
            return '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">' +
                '<circle cx="12" cy="12" r="4"/>' +
                '<path d="M12 2v2M12 20v2M4.93 4.93l1.41 1.41M17.66 17.66l1.41 1.41M2 12h2M20 12h2M6.34 17.66l-1.41 1.41M19.07 4.93l-1.41 1.41"/>' +
                '</svg>';
        }
        return '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">' +
            '<path d="M21 12.79A9 9 0 1 1 11.21 3 7 7 0 0 0 21 12.79z"/>' +
            '</svg>';
    }

    function updateButtons(theme) {
        var btns = document.querySelectorAll('.btn-theme-toggle');
        var label = theme === 'dark' ? 'Modo Claro' : 'Modo Escuro';
        var title = theme === 'dark' ? 'Mudar para modo claro' : 'Mudar para modo escuro';
        btns.forEach(function (btn) {
            btn.innerHTML = iconSvg(theme) + '<span>' + label + '</span>';
            btn.setAttribute('title', title);
            btn.setAttribute('aria-label', title);
            btn.setAttribute('aria-pressed', theme === 'dark' ? 'true' : 'false');
        });
    }

    function createToggleButton(extraClass) {
        var btn = document.createElement('button');
        btn.type = 'button';
        btn.className = 'btn-theme-toggle' + (extraClass ? ' ' + extraClass : '');
        btn.addEventListener('click', function () {
            var current = document.documentElement.getAttribute('data-theme') === 'dark' ? 'dark' : 'light';
            applyTheme(current === 'dark' ? 'light' : 'dark');
        });
        return btn;
    }

    // Aplica imediatamente para evitar flash
    var initial = getSavedTheme();
    document.documentElement.setAttribute('data-theme', initial);

    function mountToggle() {
        if (document.querySelector('.btn-theme-toggle')) {
            updateButtons(document.documentElement.getAttribute('data-theme') || 'light');
            return;
        }
        var footer = document.querySelector('.sidebar-footer');
        if (footer) {
            var logoutForm = footer.querySelector('.logout-form');
            var btn = createToggleButton('');
            if (logoutForm) {
                footer.insertBefore(btn, logoutForm);
            } else {
                footer.appendChild(btn);
            }
        } else {
            var floatingBtn = createToggleButton('btn-theme-floating');
            document.body.appendChild(floatingBtn);
        }
        updateButtons(document.documentElement.getAttribute('data-theme') || 'light');
    }

    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', mountToggle);
    } else {
        mountToggle();
    }
})();
