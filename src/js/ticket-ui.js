function assigneePicker(label, onChange = () => {}, allowEmpty = true) {
  const node = element('div', 'assignee-picker');
  const trigger = actionButton('', 'assignee-trigger');
  trigger.setAttribute('aria-label', label);
  trigger.setAttribute('aria-expanded', 'false');
  const menu = element('div', 'assignee-menu');
  menu.hidden = true;
  const searchLabel = withIcon(element('label', 'field-icon'), 'search');
  const search = element('input');
  search.type = 'search';
  search.placeholder = 'Найти разработчика';
  search.setAttribute('aria-label', 'Найти разработчика');
  searchLabel.append(search);
  const options = element('div', 'assignee-options');
  menu.append(searchLabel, options);
  node.append(trigger, menu);
  let members = [];
  let value = '';

  function renderTrigger() {
    const selected = members.find(member => member.id === value);
    trigger.replaceChildren(person(selected, 'sm', allowEmpty ? 'Не назначен' : 'Выберите ответственного'), icon('down'));
  }
  function close() {
    menu.hidden = true;
    trigger.setAttribute('aria-expanded', 'false');
  }
  function select(member) {
    value = member?.id || '';
    renderTrigger();
    close();
    trigger.focus();
    onChange(value);
  }
  function renderOptions() {
    const query = search.value.toLocaleLowerCase('ru').trim();
    options.replaceChildren();
    const candidates = members.filter(member => member.name.toLocaleLowerCase('ru').includes(query));
    const choices = allowEmpty && !query ? [null, ...candidates] : candidates;
    for (const member of choices) {
      const option = actionButton('', 'assignee-option');
      option.setAttribute('aria-pressed', String(value === (member?.id || '')));
      const identity = element('span', 'person-text');
      identity.append(element('span', '', member?.name || 'Не назначать'));
      if (member) {
        identity.append(element('small', '', member.inProgressTickets === undefined
          ? roleNames[member.role] : 'В работе: ' + member.inProgressTickets));
      }
      option.append(avatar(member?.name, member?.role), identity);
      if (value === (member?.id || '')) option.append(icon('check'));
      option.addEventListener('click', () => select(member));
      options.append(option);
    }
    if (!choices.length) options.append(emptyState('Никого не найдено', 'search'));
  }
  trigger.addEventListener('click', () => {
    if (!menu.hidden) { close(); return; }
    search.value = '';
    renderOptions();
    menu.hidden = false;
    trigger.setAttribute('aria-expanded','true');
    search.focus();
  });
  search.addEventListener('input', renderOptions);
  search.addEventListener('keydown', event => {
  if (event.key !== 'Enter') return;

  event.preventDefault();

  const query = search.value.toLocaleLowerCase('ru').trim();

  const candidates = members.filter(member =>
    member.name.toLocaleLowerCase('ru').includes(query)
  );

  if (candidates.length === 1) {
    select(candidates[0]);
  }
});
  node.addEventListener('keydown', event => {
    if (event.key === 'Escape' && !menu.hidden) {
      event.preventDefault();
      event.stopPropagation();
      close();
      trigger.focus();
    }
  });
  node.addEventListener('focusout', event => {
    if (!node.contains(event.relatedTarget)) close();
  });
  renderTrigger();
  return {
    node,
    setMembers(list) {
      members = list.filter(member => ASSIGNEE_ROLES.includes(member.role));
      if (!members.some(member => member.id === value)) value = '';
      renderTrigger();
      renderOptions();
    },
    get value() { return value; },
    set value(id) { value = id || ''; renderTrigger(); },
    set disabled(disabled) { trigger.disabled = disabled; if (disabled) close(); },
    focus() { trigger.focus(); }
  };
}

function fileType(file) {
  if (file.type && ['LOG','SCREENSHOT','FILE','COMMIT_LINK'].includes(file.type)) return file.type;
  const filename = (file.name || '').toLowerCase();
  if (/\.(png|jpe?g|gif|webp)$/.test(filename)) return 'SCREENSHOT';
  return /\.log$/.test(filename) ? 'LOG' : 'FILE';
}

function fileSize(size) {
  if (size === null || size === undefined) return '';
  if (size < 1024) return size + ' Б';
  if (size < 1048576) return Math.round(size / 1024) + ' КБ';
  return (size / 1048576).toFixed(1).replace('.', ',') + ' МБ';
}

function safeLink(value) {
  try {
    const url = new URL(value);
    return ['http:', 'https:'].includes(url.protocol) && url.hostname && value.length <= 2000
      ? url.href : null;
  } catch { return null; }
}

function linkInfo(value) {
  const url = new URL(value);
  const path = url.pathname.replace(/\/$/, '');
  const mr = path.match(/(?:merge_requests|pull)\/(\d+)$/);
  const commit = path.match(/commits?\/([a-f0-9]+)$/i);
  if (mr) return { label: mr[0], kind: 'Merge request', tile: 'merge-tile', icon: 'git', host: url.hostname };
  if (commit) return { label: commit[1].slice(0, 12), kind: 'Коммит', tile: 'commit-tile', icon: 'commit', host: url.hostname };
  return { label: url.hostname + path, kind: 'Ссылка на решение', tile: 'merge-tile', icon: 'link', host: url.hostname };
}

function fileCard(file, { endpoint, members, onRemove } = {}) {
  const type = fileType(file);
  const isLink = type === 'COMMIT_LINK' && safeLink(file.url);
  const info = isLink ? linkInfo(file.url) : null;
  const tile = element('span', 'file-tile' + (type === 'SCREENSHOT' ? ' image-tile' : info ? ' ' + info.tile : ''));
  tile.append(icon(info ? info.icon : type === 'SCREENSHOT' ? 'image' : 'file'));
  const text = element('span', 'file-card-text');
  const href = isLink || (endpoint && file.number ? endpoint + '/attachments/' + file.number : null);
  const name = element(href ? 'a' : 'span', '', info?.label || file.name);
  if (href) {
    name.href = href;
    if (isLink) { name.target = '_blank'; name.rel = 'noopener noreferrer'; }
  }
  const meta = [
    info?.kind || ({ LOG: 'Лог', SCREENSHOT: 'Скриншот', FILE: 'Файл' })[type] || 'Ссылка',
    info?.host || fileSize(file.size),
    members?.find(member => member.id === file.addedBy)?.name
  ].filter(Boolean).join(' · ');
  text.append(name, element('small', '', meta));
  const card = element('div', 'file-card');
  card.append(tile,text);
  if (onRemove) {
    const remove = actionButton('', 'icon-button file-action', 'close');
    remove.setAttribute('aria-label', 'Удалить ' + (info?.label || file.name));
    remove.addEventListener('click', onRemove);
    card.append(remove);
  } else if (href) {
    const anchor = element('a', 'file-action');
    anchor.href = href;
    anchor.setAttribute('aria-label', isLink ? 'Открыть ссылку' : 'Скачать ' + file.name);
    if (isLink) { anchor.target = '_blank'; anchor.rel = 'noopener noreferrer'; }
    else anchor.download = file.name;
    anchor.append(icon(isLink ? 'right' : 'download'));
    card.append(anchor);
  }
  return card;
}

const MAX_FILE = 20 * 1024 * 1024;
const MAX_UPLOAD = 40 * 1024 * 1024 - 64 * 1024;

function validateFiles(files) {
  if (files.some(file => file.size > MAX_FILE || !file.size || file.name.length > 300)) {
    return 'Файл должен быть непустым, не больше 20 МБ, имя — до 300 символов.';
  }
  if (files.reduce((sum,file) => sum + file.size,0) > MAX_UPLOAD) {
    return 'Общий объём файлов в одном запросе должен быть меньше 40 МБ.';
  }
  return '';
}

function filePicker({ compact = false } = {}) {
  const node = element('div', 'file-picker');
  const input = element('input');
  input.type = 'file';
  input.multiple = true;
  input.hidden = true;
  const grid = element('div', 'file-grid');
  const error = element('p', 'error');
  error.setAttribute('role','alert');
  const drop = element('div', 'file-drop');
  const line = element('div', 'upload-line');
  line.append(icon('upload'), element('span', '', compact ? 'Прикрепите логи или скриншоты' : 'Перетащите логи и скриншоты сюда или'));
  const choose = actionButton('выберите файлы', 'link-button');
  choose.addEventListener('click', () => input.click());
  line.append(choose);
  drop.append(line, element('small', '', 'PNG, JPG, LOG, TXT — до 20 МБ на файл'));
  node.append(input, drop, error, grid);
  let files = [];

  function render() {
    grid.replaceChildren();
    files.forEach((file,index) => grid.append(fileCard(file, {
      onRemove() { files.splice(index,1); setError(error,null); render(); }
    })));
  }
  function add(incoming) {
    const next = [...files];
    for (const file of incoming) {
      if (!next.some(previous => previous.name === file.name
          && previous.size === file.size && previous.lastModified === file.lastModified)) next.push(file);
    }
    const validation = validateFiles(next);
    setError(error, validation);
    if (!validation) { files = next; render(); }
    input.value = '';
  }
  input.addEventListener('change', () => add(input.files));
  drop.addEventListener('dragover', event => { event.preventDefault(); drop.classList.add('drag-over'); });
  drop.addEventListener('dragleave', () => drop.classList.remove('drag-over'));
  drop.addEventListener('drop', event => {
    event.preventDefault();
    drop.classList.remove('drag-over');
    add(event.dataTransfer.files);
  });
  return {
    node,
    get files() { return [...files]; },
    clear() { files = []; setError(error,null); render(); }
  };
}

function ticketDialog(title, subtitle, className = '') {
  const dialog = element('dialog', className);
  const heading = element('div','dialog-heading');
  const text = element('div');
  text.append(element('h2', '', title));
  if (subtitle) text.append(element('p','muted',subtitle));
  const close = actionButton('', 'icon-button','close');
  close.setAttribute('aria-label','Закрыть');
  close.dataset.close = '';
  heading.append(text,close);
  dialog.setAttribute('aria-label',title);
  dialog.append(heading);
  document.body.append(dialog);
  wireDialog(dialog);
  dialog.addEventListener('close', () => dialog.remove());
  return dialog;
}

function dialogButtons(confirmText, color, iconName) {
  const controls = element('div','dialog-actions');
  const cancel = actionButton('Отмена','ghost');
  cancel.dataset.close = '';
  const submit = actionButton(confirmText,color,iconName);
  submit.type = 'submit';
  controls.append(cancel,submit);
  return { controls, cancel, submit };
}

function localDateInput(value) {
  if (!value) return '';
  const date = new Date(value);
  return [date.getFullYear(),String(date.getMonth()+1).padStart(2,'0'),String(date.getDate()).padStart(2,'0')].join('-');
}
