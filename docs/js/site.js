(function () {
  'use strict';

  var root = document.documentElement;
  var themeBtn = document.getElementById('themeToggleBtn');
  var themeIcon = document.getElementById('themeToggleIcon');
  var themeLabel = document.getElementById('themeToggleLabel');
  var mobileMenuBtn = document.getElementById('mobileMenuBtn');
  var mobileDrawer = document.getElementById('mobileNavDrawer');
  var copyCmdBtn = document.getElementById('copyCmdBtn');
  var buildCmdText = document.getElementById('buildCmdText');

  function syncThemeButton() {
    var current = root.getAttribute('data-theme') || 'dark';
    var isDark = current === 'dark';
    if (themeIcon) themeIcon.textContent = isDark ? '☀' : '☾';
    if (themeLabel) themeLabel.textContent = isDark ? 'Light' : 'Dark';
  }

  if (themeBtn) {
    syncThemeButton();
    themeBtn.addEventListener('click', function () {
      var next = root.getAttribute('data-theme') === 'light' ? 'dark' : 'light';
      root.setAttribute('data-theme', next);
      try {
        localStorage.setItem('shadow-geist-theme', next);
      } catch (e) {}
      syncThemeButton();
    });
  }

  if (mobileMenuBtn && mobileDrawer) {
    mobileMenuBtn.addEventListener('click', function () {
      var isHidden = mobileDrawer.hasAttribute('hidden');
      if (isHidden) {
        mobileDrawer.removeAttribute('hidden');
        mobileMenuBtn.setAttribute('aria-expanded', 'true');
      } else {
        mobileDrawer.setAttribute('hidden', '');
        mobileMenuBtn.setAttribute('aria-expanded', 'false');
      }
    });

    mobileDrawer.addEventListener('click', function (e) {
      if (e.target.tagName === 'A') {
        mobileDrawer.setAttribute('hidden', '');
        mobileMenuBtn.setAttribute('aria-expanded', 'false');
      }
    });

    document.addEventListener('keydown', function (e) {
      if (e.key === 'Escape' && !mobileDrawer.hasAttribute('hidden')) {
        mobileDrawer.setAttribute('hidden', '');
        mobileMenuBtn.setAttribute('aria-expanded', 'false');
      }
    });
  }

  if (copyCmdBtn && buildCmdText && navigator.clipboard) {
    copyCmdBtn.addEventListener('click', function () {
      navigator.clipboard.writeText(buildCmdText.textContent).then(function () {
        copyCmdBtn.textContent = 'Copied';
        setTimeout(function () {
          copyCmdBtn.textContent = 'Copy';
        }, 1600);
      });
    });
  }
})();
