function rolePermissions(role) {
  const lead = ['TEAM_LEAD', 'SUPERUSER'].includes(role);
  return {
    lead,
    createProject: lead,
    createTicket: lead || role === 'TESTER',
    develop: lead || role === 'DEVELOPER',
    review: lead || role === 'TESTER'
  };
}

const roleNames = {
  TEAM_LEAD: 'Тимлид', DEVELOPER: 'Разработчик',
  TESTER: 'Тестировщик', SUPERUSER: 'Администратор'
};

function element(tag, className, text) {
  const node = document.createElement(tag);
  if (className) node.className = className;
  if (text !== undefined && text !== null) node.textContent = text;
  return node;
}

function icon(name) {
  const svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
  svg.setAttribute('class', 'icon');
  svg.setAttribute('aria-hidden', 'true');
  svg.setAttribute('fill', 'none');
  svg.setAttribute('stroke', 'currentColor');
  svg.setAttribute('stroke-width', '1.65');
  svg.setAttribute('stroke-linecap', 'round');
  svg.setAttribute('stroke-linejoin', 'round');
  const use = document.createElementNS(svg.namespaceURI, 'use');
  use.setAttribute('href', '/svg/ui-icons.svg#' + name);
  svg.append(use);
  return svg;
}

function withIcon(node, name) {
  node.prepend(icon(name));
  return node;
}

function actionButton(text, className, iconName) {
  const button = element('button', className, text);
  button.type = 'button';
  return iconName ? withIcon(button, iconName) : button;
}

function shortName(name) {
  const parts = (name || '').trim().split(/\s+/).filter(Boolean);
  return parts.length > 1 ? parts[0][0] + '. ' + parts.slice(1).join(' ') : (parts[0] || '');
}

function avatar(name, role, size = '') {
  const parts = (name || '').trim().split(/\s+/).filter(Boolean);
  const initials = parts.length > 1
    ? parts[0][0] + parts[1][0]
    : (parts[0] || '').slice(0, 2);
  const group = role ? ' ' + role.toLowerCase().replaceAll('_', '-') : '';
  const hash = [...(name || '')].reduce((sum, char) => (sum * 31 + char.codePointAt(0)) >>> 0, 0);
  const tone = hash % (role === 'TESTER' ? 2 : 3);
  const node = element('span', 'avatar' + group + ' tone-' + tone + (size ? ' avatar-' + size : ''), initials.toUpperCase());
  node.setAttribute('aria-hidden', 'true');
  if (!name) node.classList.add('unassigned');
  return node;
}

function person(user, size = 'sm', fallback = 'Не назначен') {
  const node = element('span', 'person');
  node.append(avatar(user?.name, user?.role, size), element('span', user?.name ? '' : 'subtle', user?.displayName || user?.name || fallback));
  if (user?.name) node.title = user.name;
  return node;
}

function formatDate(value) {
  if (!value) return '—';
  if (/^\d{4}-\d{2}-\d{2}$/.test(value)) return value.split('-').reverse().join('.');
  const date = new Date(value);
  return Number.isNaN(date.valueOf()) ? '—' : date.toLocaleDateString('ru-RU');
}

function today() {
  const date = new Date();
  return [date.getFullYear(), String(date.getMonth() + 1).padStart(2, '0'), String(date.getDate()).padStart(2, '0')].join('-');
}

function notice(message, type = 'info') {
  const node = element('div', 'notice' + (type === 'info' ? '' : ' notice-' + type));
  node.append(icon(type === 'success' ? 'check' : type === 'warning' ? 'warning' : 'info'), element('span', '', message));
  return node;
}

function emptyState(message, iconName = 'folder') {
  const node = element('div', 'empty');
  node.append(icon(iconName), element('p', '', message));
  return node;
}

function badge(label, status, dot = true) {
  return element('span', 'badge ' + (status || '').toLowerCase() + (dot ? ' status-badge' : ''), label);
}

async function apiRequest(url, method = 'GET', data) {
  const multipart = data instanceof FormData;
  const response = await fetch(url, {
    method,
    headers: data !== undefined && !multipart ? { 'Content-Type': 'application/json' } : {},
    body: data === undefined ? undefined : multipart ? data : JSON.stringify(data)
  });
  if (response.status === 401 && !url.endsWith('/session')) {
    location.replace('/login.html');
    throw new Error('Войдите в аккаунт');
  }
  if (!response.ok) {
    const messages = {
      400: 'Проверьте введённые данные.',
      403: 'У вас недостаточно прав для этого действия.',
      404: 'Запись не найдена.',
      409: 'Действие недоступно в текущем состоянии. Обновите страницу и проверьте данные.',
      413: 'Слишком большой файл или объём загрузки.'
    };
    let problem;
    try { problem = await response.json(); } catch { }
    const error = new Error(problem?.message && problem.message !== 'No message available'
      ? problem.message : messages[response.status] || 'Не удалось выполнить запрос (' + response.status + ').');
    error.status = response.status;
    throw error;
  }
  if (response.status === 204) return;
  return response.headers.get('content-type')?.includes('application/json')
    ? response.json() : response.text();
}

function setError(node, error) {
  node.textContent = error ? error.message || String(error) : '';
}

function wireDialog(dialog) {
  dialog.querySelectorAll('[data-close]').forEach(button => {
    button.addEventListener('click', () => dialog.close());
  });

  let startedOutside = false;

  function isOutside(event) {
    const rect = dialog.getBoundingClientRect();

    return event.target === dialog && (
      event.clientX < rect.left ||
      event.clientX > rect.right ||
      event.clientY < rect.top ||
      event.clientY > rect.bottom
    );
  }

  dialog.addEventListener('pointerdown', event => {
    startedOutside = event.button === 0 && isOutside(event);
  });

  dialog.addEventListener('click', event => {
    if (startedOutside && isOutside(event)) {
      dialog.close();
    }

    startedOutside = false;
  });

  dialog.addEventListener('pointercancel', () => {
    startedOutside = false;
  });
}

function renderAccount(user) {
  const account = document.querySelector('.account');
  if (!account) return;
  const profile = actionButton('', 'account-profile');
  profile.setAttribute('aria-label', 'Редактировать профиль');
  const identity = element('span', 'person-text');
  identity.append(element('strong', '', user.name), element('small', '', roleNames[user.role] || user.role));
  profile.append(avatar(user.name, user.role), identity);
  profile.addEventListener('click', () => showProfile(user));
  const exit = actionButton('Выйти', 'account-exit');
  const exitIcon = new Image(15, 15);
  exitIcon.src = '/svg/back.svg';
  exitIcon.alt = '';
  exit.prepend(exitIcon);
  exit.addEventListener('click', async () => {
    exit.disabled = true;
    try {
      await apiRequest('/api/v1/session', 'DELETE');
      location.replace('/login.html');
    } catch (error) {
      alert(error.message);
      exit.disabled = false;
    }
  });
  account.replaceChildren(profile, exit);
}

function showProfile(user) {
  let dialog = document.querySelector('#profile');
  if (!dialog) {
    dialog = element('dialog');
    dialog.id = 'profile';
    dialog.setAttribute('aria-labelledby', 'profile-title');
    dialog.innerHTML = `
      <div class="dialog-heading">
        <h2 id="profile-title">Профиль</h2>
        <button class="icon-button" type="button" data-close aria-label="Закрыть">×</button>
      </div>
      <div class="profile-identity"></div>
      <form class="stack">
        <label>Имя <span class="required">*</span><input name="name" autocomplete="name" maxlength="200" required></label>
        <label>Email <span class="required">*</span><input name="email" type="email" autocomplete="email" maxlength="320" required></label>
        <label>Новый пароль <span class="subtle">(необязательно)</span>
          <span class="field-icon"><input name="password" type="password" autocomplete="new-password" maxlength="72" placeholder="Оставьте пустым, чтобы не менять"></span>
        </label>
        <p class="error" role="alert"></p>
        <div class="dialog-actions"><button class="ghost" type="button" data-close>Отмена</button><button class="primary" type="submit">Сохранить</button></div>
      </form>`;
    dialog.querySelector('.field-icon').prepend(icon('lock'));
    document.body.append(dialog);
    wireDialog(dialog);
    const form = dialog.querySelector('form');
    form.addEventListener('submit', async event => {
      event.preventDefault();
      const submit = form.querySelector('[type=submit]');
      const error = form.querySelector('.error');
      setError(error, null);
      submit.disabled = true;
      const values = Object.fromEntries(new FormData(form));
      try {
        const updated = await apiRequest('/api/v1/me', 'PATCH', values);
        Object.assign(user, updated);
        renderAccount(user);
        dialog.close();
      } catch (problem) { setError(error, problem); }
      finally { submit.disabled = false; }
    });
  }
  const identity = dialog.querySelector('.profile-identity');
  const name = element('div');
  name.append(element('strong', '', user.name), element('br'), badge(roleNames[user.role], 'role-' + user.role.toLowerCase().replaceAll('_', '-'), false));
  identity.replaceChildren(avatar(user.name, user.role, 'lg'), name);
  const form = dialog.querySelector('form');
  form.elements.name.value = user.name;
  form.elements.email.value = user.email;
  form.elements.password.value = '';
  setError(form.querySelector('.error'), null);
  dialog.showModal();
}

const sessionReady = (async () => {
  if (!document.querySelector('.account')) return null;
  try {
    const user = await apiRequest('/api/v1/me');
    const permissions = rolePermissions(user.role);
    document.querySelectorAll('[data-permission]').forEach(node => {
      node.hidden = !permissions[node.dataset.permission];
    });
    renderAccount(user);
    return user;
  } catch (error) {
    const account = document.querySelector('.account');
    if (account) account.replaceChildren(element('span', 'error', error.message));
    return null;
  }
})();
