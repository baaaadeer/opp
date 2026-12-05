const projectId = new URLSearchParams(location.search).get('id');
const endpoint = '/api/v1/projects/' + encodeURIComponent(projectId || '');
const projectError = document.querySelector('#project-error');
const versionForm = document.querySelector('#version-form');
const memberForm = document.querySelector('#member-form');
let projectData;

async function perform(button, action, message) {
  if (button) button.disabled = true;
  setError(projectError, null);
  try { await action(); await loadProject(); }
  catch (error) { setError(projectError, error.status === 409 && message ? message : error); }
  finally { if (button) button.disabled = false; }
}

function renderStats(counts) {
  const stats = document.querySelector('#project-stats');
  stats.replaceChildren();
  for (const status of ['OPEN','IN_PROGRESS','IN_REVIEW','CLOSED']) {
    const card = element('div', 'panel stat-card');
    const label = element('div', 'stat-label');
    label.append(element('span', 'stat-dot ' + status.toLowerCase()), element('span', '', statusNames[status]));
    card.append(label, element('strong', '', counts[status] || 0));
    stats.append(card);
  }
}

function renderVersions(versions, editable) {
  const body = document.querySelector('#versions');
  body.replaceChildren();
  if (!versions.length) {
    const cell = body.insertRow().insertCell();
    cell.colSpan = 5;
    cell.append(emptyState('Версий пока нет'));
  }
  for (const version of sortVersions(versions)) {
    const row = body.insertRow();
    row.insertCell().append(element('strong', '', version.number));
    row.insertCell().append(badge(version.status === 'PLANNED' ? 'Планируется' : 'Выпущена', version.status));
    row.insertCell().append(element('span', 'muted', formatDate(version.releaseDate)));
    row.insertCell().textContent = version.fixCount ?? 0;
    const controls = row.insertCell();
    if (editable && version.status === 'PLANNED') {
      const release = actionButton('Выпустить', '', 'rocket');
      release.addEventListener('click', () => {
        if (!confirm('Выпустить версию ' + version.number + '?')) return;
        perform(release, () => apiRequest(endpoint + '/versions/release', 'POST', { number: version.number }),
          'Версия уже выпущена или больше не существует.');
      });
      controls.append(release);
    }
  }
  document.querySelector('#version-controls').hidden = !editable;
}

async function renderMembers(members, project) {
  const list = document.querySelector('#members');
  list.replaceChildren();
  document.querySelector('#member-title').textContent = 'Участники · ' + members.length;
  for (const member of members) {
    const leader = member.id === project.teamLeadId;
    const item = element('li');
    item.append(projectMemberRow(member, project.canManage && !leader ? () => {
      if (!confirm('Удалить участника ' + member.name + ' из проекта?')) return;
      perform(null, () => apiRequest(endpoint + '/members/' + encodeURIComponent(member.id), 'DELETE'),
        'Участник указан в тикетах или исправлениях, поэтому его нельзя удалить.');
    } : null, leader));
    list.append(item);
  }
  memberForm.hidden = !project.canManage;
  if (project.canManage) {
    const users = await apiRequest('/api/v1/users');
    memberForm.elements.userId.replaceChildren(new Option('Добавить участника', ''));
    for (const user of users.filter(user => !members.some(member => member.id === user.id))) {
      memberForm.elements.userId.add(new Option(user.name + ' · ' + roleNames[user.role], user.id));
    }
    memberForm.querySelector('button').disabled = memberForm.elements.userId.options.length === 1;
  }
}

async function loadProject() {
  if (!projectId) { setError(projectError, 'Не указан проект.'); return; }
  try {
    const [project, versions, members] = await Promise.all(
      ['', '/versions', '/members'].map(suffix => apiRequest(endpoint + suffix))
    );
    projectData = project;
    document.querySelector('h1').textContent = project.name;
    document.querySelector('#project-description').textContent =
      [project.description, project.teamLeadName ? 'руководитель ' + project.teamLeadName : ''].filter(Boolean).join(' · ');
    document.querySelector('#edit-project').hidden = !project.canManage;
    renderStats(project.statusCounts);
    renderVersions(versions, project.canManage);
    await renderMembers(members, project);
  } catch (error) { setError(projectError, error); }
}

function editProject() {
  if (!projectData?.canManage) return;
  const dialog = element('dialog');
  dialog.setAttribute('aria-labelledby','edit-project-title');
  dialog.innerHTML = `
    <div class="dialog-heading"><h2 id="edit-project-title">Редактировать проект</h2><button type="button" class="icon-button" data-close aria-label="Закрыть">×</button></div>
    <form class="stack">
      <label>Название <span class="required">*</span><input name="name" maxlength="200" required></label>
      <label>Описание<textarea name="description"></textarea></label>
      <p class="error" role="alert"></p>
      <div class="dialog-actions"><button type="button" data-close class="ghost">Отмена</button><button type="submit" class="primary">Сохранить</button></div>
    </form>`;
  const form = dialog.querySelector('form');
  form.elements.name.value = projectData.name;
  form.elements.description.value = projectData.description || '';
  document.body.append(dialog);
  wireDialog(dialog);
  dialog.addEventListener('close', () => dialog.remove());
  form.addEventListener('submit', async event => {
    event.preventDefault();
    const submit = form.querySelector('[type=submit]');
    submit.disabled = true;
    try {
      await apiRequest(endpoint, 'PATCH', Object.fromEntries(new FormData(form)));
      await loadProject();
      dialog.close();
    } catch (error) { setError(form.querySelector('.error'), error); }
    finally { submit.disabled = false; }
  });
  dialog.showModal();
}

withIcon(document.querySelector('#edit-project'), 'edit').addEventListener('click', editProject);
withIcon(versionForm.querySelector('button'), 'plus');
versionForm.addEventListener('submit', event => {
  event.preventDefault();
  perform(versionForm.querySelector('button'), async () => {
    await apiRequest(endpoint + '/versions', 'POST', { number: versionForm.elements.number.value });
    versionForm.reset();
  }, 'Такая версия уже существует.');
});
memberForm.addEventListener('submit', event => {
  event.preventDefault();
  perform(memberForm.querySelector('button'), async () => {
    await apiRequest(endpoint + '/members', 'POST', { userId: memberForm.elements.userId.value });
    memberForm.reset();
  });
});
sessionReady.then(user => { if (user) loadProject(); });
