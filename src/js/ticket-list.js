const filters = document.querySelector('#filters');
const tabs = document.querySelector('#tabs');
const rows = document.querySelector('tbody');
const listError = document.querySelector('#list-error');
const pagination = document.querySelector('#pagination');
let queryVersion = 0;
let scope = 'all';
let page = 0;
let pageSize = 7;
let currentUser;
let noProjects = false;
let memberMap = new Map();

const testerTabs = [['all', 'Все'], ['createdByMe', 'Созданные мной'], ['drafts', 'Черновики']];
const developerTabs = [['active', 'Актуальные'], ['assignedToMe', 'Назначенные мне']];
const leadTabs = [['all', 'Все'], ['unassigned', 'Без ответственного'], ['overdue', 'Просроченные'], ['drafts', 'Черновики']];

function renderTabs(config) {
  tabs.replaceChildren();
  for (const [key, label] of config) {
    const button = actionButton(label, key === scope ? 'active' : '');
    button.dataset.scope = key;
    button.setAttribute('aria-pressed', String(key === scope));
    button.append(element('span', 'tab-count', '…'));
    button.addEventListener('click', () => {
      scope = key;
      page = 0;
      for (const tab of tabs.children) {
        tab.classList.toggle('active', tab === button);
        tab.setAttribute('aria-pressed', String(tab === button));
      }
      loadTickets();
    });
    tabs.append(button);
  }
}

function renderTickets(items) {
  rows.replaceChildren();
  if (!items.length) {
    const td = rows.insertRow().insertCell();
    td.colSpan = 7;
    td.append(noProjects
      ? emptyState('Вы пока не состоите ни в одном проекте', 'folder')
      : emptyState('Тикетов не найдено', 'search'));
    return;
  }
  for (const ticket of items) {
    const row = rows.insertRow();
    const url = '/src/pages/' + (ticket.status === 'DRAFT' ? 'ticket-form.html' : 'ticket.html') + ticketLink(ticket.projectId, ticket.number);
    row.dataset.clickable = '';
    row.addEventListener('click', event => {
      if (!event.target.closest('a,button')) location.href = url;
    });
    const idCell = row.insertCell();
    idCell.className = 'ticket-id';
    idCell.textContent = 'BT-' + ticket.number;
    const link = element('a', 'ticket-link', ticket.title || 'Черновик');
    link.href = url;
    row.insertCell().append(link);
    row.insertCell().append(priorityLabel(ticket.priority));
    const project = row.insertCell();
    project.className = 'table-project';
    project.textContent = [ticket.projectName, ticket.versionNumber].filter(Boolean).join(' · ') || '—';
    row.insertCell().append(statusBadge(ticket.status));

    const assignee = row.insertCell();
    if (ticket.assigneeId) {
      const member = memberMap.get(ticket.assigneeId);
      const label = shortName(ticket.assigneeName) + (ticket.assigneeId === currentUser.id ? ' (вы)' : '');
      assignee.append(person({ name: ticket.assigneeName, displayName: label, role: ticket.assigneeRole || member?.role }, 'sm'));
    } else if (rolePermissions(currentUser.role).lead && ticket.status === 'OPEN') {
      const assign = withIcon(element('a', 'assign-link', 'Назначить'), 'plus');
      assign.href = url + '&assign=1';
      assignee.append(assign);
    } else {
      assignee.append(person(null, 'sm', 'не назначен'));
    }

    const deadline = row.insertCell();
    deadline.className = 'table-deadline';
    deadline.textContent = formatDate(ticket.deadline);
    if (overdue(ticket)) {
      deadline.classList.add('deadline-overdue');
      deadline.append(element('small', '', 'просрочен'));
    }
  }
}

function renderPages(total, count) {
  const pages = Math.max(1, Math.ceil(total / pageSize));
  document.querySelector('#count').textContent = 'Показано ' + count + ' из ' + total;
  pagination.replaceChildren();
  function add(label, index, disabled, iconName) {
    const button = actionButton(label, '', iconName);
    button.disabled = disabled;
    if (iconName) button.setAttribute('aria-label', iconName === 'left' ? 'Предыдущая страница' : 'Следующая страница');
    if (!iconName && index === page) button.setAttribute('aria-current', 'page');
    button.addEventListener('click', () => { page = index; loadTickets(); });
    pagination.append(button);
  }
  if (total === 0) return;
  add('', page - 1, page === 0, 'left');
  const start = Math.max(0, Math.min(page - 2, pages - 5));
  const end = Math.min(pages, start + 5);
  if (start > 0) pagination.append(element('span', 'subtle', '…'));
  for (let i = start; i < end; i++) add(String(i + 1), i, false);
  if (end < pages) pagination.append(element('span', 'subtle', '…'));
  add('', page + 1, page >= pages - 1, 'right');
}

async function loadTickets() {
  const version = ++queryVersion;
  setError(listError, null);
  const params = new URLSearchParams();
  for (const [name, value] of new FormData(filters)) {
    if (value) params.set(name, value);
  }
  const query = new URLSearchParams(params);
  query.set('scope', scope);
  query.set('page', String(page));
  query.set('size', String(pageSize));
  try {
    const [data, counts] = await Promise.all([
      apiRequest('/api/v1/tickets?' + query),
      apiRequest('/api/v1/tickets/counts?' + params)
    ]);
    if (version !== queryVersion) return;
    if (page > 0 && page * pageSize >= data.total) {
      page = Math.max(0, Math.ceil(data.total / pageSize) - 1);
      return loadTickets();
    }
    renderTickets(data.items);
    for (const button of tabs.children) {
      button.querySelector('.tab-count').textContent = counts[button.dataset.scope] ?? 0;
    }
    renderPages(data.total, data.items.length);
  } catch (error) {
    if (version === queryVersion) setError(listError, error);
  }
}

async function initialize() {
  currentUser = await sessionReady;
  if (!currentUser) return;
  const actions = document.querySelector('#list-actions');
  const subtitle = document.querySelector('#list-subtitle');
  if (rolePermissions(currentUser.role).lead) {
    subtitle.textContent = 'Все баги ваших проектов. Назначайте ответственных и следите за сроками';
    const create = actionButton('Внести проект', '', 'plus');
    create.addEventListener('click', () => openCreateProject(currentUser, () => location.reload()));
    actions.append(create);
    renderTabs(leadTabs);
  } else if (currentUser.role === 'DEVELOPER') {
    subtitle.textContent = 'Актуальные баги ваших проектов — выберите тикет и возьмите его в работу';
    scope = 'active';
    pageSize = 6;
    renderTabs(developerTabs);
  } else {
    const create = withIcon(element('a', 'button primary', 'Создать тикет'), 'plus');
    create.href = '/src/pages/ticket-form.html';
    actions.append(create);
    renderTabs(testerTabs);
  }
  if (rolePermissions(currentUser.role).lead) {
    const createTicket = withIcon(element('a', 'button ghost', 'Создать тикет'), 'plus');
    createTicket.href = '/src/pages/ticket-form.html';
    actions.append(createTicket);
  }
  for (const [name, options] of Object.entries({status: statusNames, priority: priorityNames})) {
    for (const [value, label] of Object.entries(options)) {
      
      if (name === 'status' && value === 'DRAFT') continue;
      filters.elements[name].add(new Option(label, value));

    }
  }
  filters.addEventListener('submit', event => { event.preventDefault(); page = 0; loadTickets(); });
  let searchTimer;
  filters.addEventListener('input', event => {
    clearTimeout(searchTimer);
    page = 0;
    if (event.target.name === 'search') searchTimer = setTimeout(loadTickets, 180);
    else loadTickets();
  });
  filters.addEventListener('reset', () => {
    clearTimeout(searchTimer);
    page = 0;
    setTimeout(loadTickets, 0);
  });
  try {
    const projects = await apiRequest('/api/v1/projects');
    noProjects = projects.length === 0 && !rolePermissions(currentUser.role).lead;
    if (noProjects) {
      subtitle.textContent = 'Попросите тимлида добавить вас в проект, чтобы начать работу с тикетами.';
      actions.hidden = true;
    }
    for (const project of projects) {
      filters.elements.projectId.add(new Option(project.project_name, project.id));
      for (const member of project.members || []) memberMap.set(member.id, member);
    }
    for (const member of [...memberMap.values()].sort((a,b) => a.name.localeCompare(b.name,'ru'))) {
      if (ASSIGNEE_ROLES.includes(member.role)) filters.elements.assigneeId.add(new Option(member.name, member.id));
    }
  } catch (error) { setError(listError, error); }
  await loadTickets();
}
initialize();
