/*
 * Copyright 2026 FuzzyForge
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
(function () {
  // Default to dark theme to match fuzzyforge.org unless the user explicitly chose light mode
  try {
    if (!localStorage.getItem('yupiik-theme')) {
      document.documentElement.setAttribute('data-theme', 'dark');
    }
  } catch (e) {
    document.documentElement.setAttribute('data-theme', 'dark');
  }

  function initLangSwitch() {
    var actions = document.querySelector('.header-actions');
    if (!actions || document.getElementById('lang-toggle')) {
      return;
    }

    var path = window.location.pathname;
    var hash = window.location.hash || '';
    var isFr = /\/fr(\/|$)/.test(path);
    var targetUrl;

    if (isFr) {
      targetUrl = path.replace(/\/fr(\/|$)/, '$1') + hash;
      if (!targetUrl || targetUrl.charAt(0) !== '/') {
        targetUrl = '/' + targetUrl;
      }
    } else {
      var lastSlash = path.lastIndexOf('/');
      var dir = lastSlash >= 0 ? path.slice(0, lastSlash + 1) : '/';
      var file = lastSlash >= 0 ? path.slice(lastSlash + 1) : path;
      targetUrl = dir + 'fr/' + (file || 'index.html') + hash;
    }

    var link = document.createElement('a');
    link.id = 'lang-toggle';
    link.className = 'icon-btn';
    link.href = targetUrl;
    link.title = isFr ? 'Switch to English' : 'Passer en français';
    link.setAttribute('aria-label', link.title);
    link.style.cssText = 'font-size:0.75rem;font-weight:700;text-decoration:none;letter-spacing:0.04em;width:auto;padding:0 10px;';
    link.textContent = isFr ? 'EN' : 'FR';

    var themeToggle = document.getElementById('theme-toggle');
    if (themeToggle && themeToggle.parentNode === actions) {
      actions.insertBefore(link, themeToggle);
    } else {
      actions.appendChild(link);
    }
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', initLangSwitch);
  } else {
    initLangSwitch();
  }
})();
