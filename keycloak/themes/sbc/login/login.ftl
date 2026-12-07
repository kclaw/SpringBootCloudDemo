<#-- SpringBootCloud login page (theme: sbc). Replaces keycloak.v2/login/login.ftl. -->
<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <meta name="robots" content="noindex, nofollow">
  <title>${msg("loginTitle",(realm.displayName!''))}</title>
  <link rel="icon" href="data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 64 64'%3E%3Crect width='64' height='64' rx='14' fill='%234f46e5'/%3E%3Ctext x='32' y='44' font-family='system-ui,sans-serif' font-size='34' font-weight='700' fill='white' text-anchor='middle'%3ES%3C/text%3E%3C/svg%3E">
  <#if properties.stylesCommon?has_content>
    <#list properties.stylesCommon?split(' ') as style>
      <link href="${url.resourcesCommonPath}/${style}" rel="stylesheet">
    </#list>
  </#if>
  <#if properties.styles?has_content>
    <#list properties.styles?split(' ') as style>
      <link href="${url.resourcesPath}/${style}" rel="stylesheet">
    </#list>
  </#if>
</head>
<body class="sbc-body">
  <main class="sbc-shell">
    <section class="sbc-card" aria-labelledby="sbc-title">
      <aside class="sbc-brand" aria-hidden="true">
        <div class="sbc-logo">
          <span class="sbc-logo-mark">S</span>
          <span class="sbc-logo-text">SpringBootCloud</span>
        </div>
        <h1>One account.<br>Everything in one place.</h1>
        <p>Sign in to shop the catalog, place orders and track them through the API gateway.</p>
        <ul class="sbc-points">
          <li><span class="sbc-dot"></span>Single sign-on with OIDC</li>
          <li><span class="sbc-dot"></span>Object-level authorization</li>
          <li><span class="sbc-dot"></span>Authorization Code + PKCE (no client secret)</li>
        </ul>
        <div class="sbc-glow sbc-glow-a"></div>
        <div class="sbc-glow sbc-glow-b"></div>
      </aside>

      <div class="sbc-panel">
        <header class="sbc-panel-head">
          <div class="sbc-logo sbc-logo-compact">
            <span class="sbc-logo-mark">S</span>
            <span class="sbc-logo-text">SpringBootCloud</span>
          </div>
          <h2 id="sbc-title">${msg("loginAccountTitle")}</h2>
          <p class="sbc-subtitle">Use your account to continue.</p>
        </header>

        <#if message?has_content && (message.type != 'warning' || !isAppInitiatedAction??)>
          <div class="sbc-alert sbc-alert-${message.type}" role="alert">
            <span class="sbc-alert-icon" aria-hidden="true"></span>
            <span>${kcSanitize(message.summary)?no_esc}</span>
          </div>
        </#if>

        <#if !realm.password>
          <div class="sbc-alert sbc-alert-error" role="alert">Password login is disabled for this realm.</div>
        <#else>
          <form id="kc-form-login" action="${url.loginAction}" method="post" novalidate="novalidate">
            <#if !usernameHidden??>
              <#assign usernameLabel>
                <#if !realm.loginWithEmailAllowed>${msg("username")}<#elseif !realm.registrationEmailAsUsername>${msg("usernameOrEmail")}<#else>${msg("email")}</#if>
              </#assign>
              <div class="sbc-field">
                <label for="username">${usernameLabel}</label>
                <input id="username" name="username" type="text"
                       value="${(login.username!'')}"
                       autocomplete="username" autofocus
                       aria-invalid="<#if messagesPerField.existsError('username')>true<#else>false</#if>">
                <#if messagesPerField.existsError('username')>
                  <span class="sbc-error" id="input-error-username">${kcSanitize(messagesPerField.get('username'))?no_esc}</span>
                </#if>
              </div>
            </#if>

            <div class="sbc-field">
              <div class="sbc-label-row">
                <label for="password">${msg("password")}</label>
                <#if realm.resetPasswordAllowed>
                  <a class="sbc-link" href="${url.loginResetCredentialsUrl}">${msg("doForgotPassword")}</a>
                </#if>
              </div>
              <div class="sbc-password">
                <input id="password" name="password" type="password"
                       autocomplete="current-password"
                       aria-invalid="<#if messagesPerField.existsError('password')>true<#else>false</#if>">
                <button type="button" class="sbc-eye" data-toggle-password
                        aria-label="${msg('showPassword')}" aria-controls="password">Show</button>
              </div>
              <#if messagesPerField.existsError('password')>
                <span class="sbc-error" id="input-error-password">${kcSanitize(messagesPerField.get('password'))?no_esc}</span>
              </#if>
            </div>

            <#if realm.rememberMe && !usernameHidden??>
              <label class="sbc-check">
                <input type="checkbox" name="rememberMe" <#if login.rememberMe??>checked</#if>>
                <span>${msg("rememberMe")}</span>
              </label>
            </#if>

            <input type="hidden" id="id-hidden-input" name="credentialId"
                   <#if auth.selectedCredential?has_content>value="${auth.selectedCredential}"</#if>>

            <button id="kc-login" name="login" type="submit" class="sbc-submit">
              <span class="sbc-submit-label">${msg("doLogIn")}</span>
              <span class="sbc-submit-arrow" aria-hidden="true">&rarr;</span>
            </button>
          </form>
        </#if>

        <#if realm.password && realm.registrationAllowed && !registrationDisabled??>
          <p class="sbc-register">
            ${msg("noAccount")} <a href="${url.registrationUrl}">${msg("doRegister")}</a>
          </p>
        </#if>

        <#if social.providers?? && social.providers?has_content>
          <div class="sbc-social">
            <span class="sbc-divider">or continue with</span>
            <#list social.providers as p>
              <a class="sbc-social-link sbc-social-${p.alias?lower_case}" href="${p.loginUrl}"
                 aria-label="Continue with ${p.displayName!p.alias}">
                <#if p.alias == 'facebook'>
                  <span class="sbc-social-icon" aria-hidden="true">
                    <svg viewBox="0 0 24 24" width="18" height="18" fill="currentColor"><path d="M22 12.06C22 6.5 17.52 2 12 2S2 6.5 2 12.06c0 5.02 3.66 9.18 8.44 9.94v-7.03H7.9v-2.91h2.54V9.85c0-2.51 1.49-3.9 3.77-3.9 1.09 0 2.24.2 2.24.2v2.46h-1.26c-1.24 0-1.63.77-1.63 1.56v1.89h2.78l-.44 2.91h-2.34V22c4.78-.76 8.44-4.92 8.44-9.94Z"/></svg>
                  </span>
                  <span>Continue with Facebook</span>
                <#else>
                  <span>Continue with ${p.displayName!p.alias}</span>
                </#if>
              </a>
            </#list>
          </div>
        </#if>

        <#if auth?has_content && auth.showTryAnotherWayLink()>
          <form id="kc-select-try-another-way-form" action="${url.loginAction}" method="post">
            <input type="hidden" name="tryAnotherWay" value="on">
            <a href="javascript:document.getElementById('kc-select-try-another-way-form').requestSubmit()"
               class="sbc-link">${msg("doTryAnotherWay")}</a>
          </form>
        </#if>

        <p class="sbc-foot">Secured by Keycloak &middot; OIDC Authorization Code</p>
      </div>
    </section>
  </main>

  <script>
    (function () {
      var toggle = document.querySelector('[data-toggle-password]');
      var input = document.getElementById('password');
      if (!toggle || !input) return;
      toggle.addEventListener('click', function () {
        var show = input.type === 'password';
        input.type = show ? 'text' : 'password';
        toggle.textContent = show ? 'Hide' : 'Show';
        toggle.setAttribute('aria-label', show ? 'Hide password' : 'Show password');
      });
    })();
    (function () {
      var form = document.getElementById('kc-form-login');
      if (!form) return;
      form.addEventListener('submit', function () {
        var button = document.getElementById('kc-login');
        if (!button) return;
        button.disabled = true;
        button.classList.add('is-loading');
        var label = button.querySelector('.sbc-submit-label');
        if (label) label.textContent = 'Signing in\u2026';
      });
    })();
  </script>
</body>
</html>
