function projectMemberRow(member, onRemove, leader = false) {
  const row = element('div', 'member-row');
  const identity = element('div', 'person-text');
  identity.append(element('strong', '', member.name), element('small', '', (roleNames[member.role] || '') + (leader ? ' · руководитель' : '')));
  row.append(avatar(member.name, member.role), identity);
  if (onRemove) {
    const remove = actionButton('', 'icon-button', 'close');
    remove.setAttribute('aria-label', 'Удалить ' + member.name);
    remove.addEventListener('click', onRemove);
    row.append(remove);
  }
  return row;
}

async function openCreateProject(user, onCreated) {
  const existing = document.querySelector('#project-create');
  if (existing) existing.remove();
  const dialog = element('dialog', 'dialog-wide project-dialog');
  dialog.id = 'project-create';
  dialog.setAttribute('aria-labelledby', 'create-project-title');
  dialog.innerHTML = `
    <div class="dialog-heading"><h2 id="create-project-title">Внести проект</h2>
      <button class="icon-button" type="button" data-close aria-label="Закрыть">×</button></div>
    <form class="stack">
      <label>Название <span class="required">*</span><input name="name" maxlength="200" required placeholder="Название проекта"></label>
      <label>Описание <span class="subtle">(необязательно)</span><textarea name="description" rows="3"></textarea></label>
      <div><label for="new-project-version">Версии <span class="required">*</span></label>
        <div class="versions-field" id="version-chips"><input id="new-project-version" name="version" maxlength="50" placeholder="Введите версию и нажмите Enter"></div>
        <p class="subtle" style="margin-top:5px">Без версии тестировщик не сможет указать, где найден баг</p></div>
      <div><p class="field-label">Участники</p><div class="project-user-list"></div>
        <div class="inline-form"><input name="memberEmail" type="email" maxlength="320" autocomplete="off" placeholder="Email участника" aria-label="Email участника"><button type="button" data-add-member>Добавить</button></div>
        <p class="subtle" style="margin-top:8px">Вы станете руководителем проекта и будете добавлены в участники</p></div>
      <p class="error" role="alert"></p>
      <div class="dialog-actions"><button type="button" class="ghost" data-close>Отмена</button><button type="submit" class="primary">Создать проект</button></div>
    </form>`;
  document.body.append(dialog);
  wireDialog(dialog);
  dialog.showModal();
  const form = dialog.querySelector('form');
  const errorNode = form.querySelector('.error');
  const versionInput = form.elements.version;
  const chips = dialog.querySelector('#version-chips');
  const selectedVersions = new Set();
  const selectedMembers = new Map();

  function renderVersions() {
    chips.replaceChildren();
    for (const version of selectedVersions) {
      const chip = element('span', 'version-chip', version);
      const remove = actionButton('', '', 'close');
      remove.setAttribute('aria-label', 'Удалить версию ' + version);
      remove.addEventListener('click', () => { selectedVersions.delete(version); renderVersions(); });
      chip.append(remove);
      chips.append(chip);
    }
    chips.append(versionInput);
  }
  function addVersion() {
    const value = versionInput.value.trim();
    if (value) {
      selectedVersions.add(value);
      versionInput.value = '';
      renderVersions();
      versionInput.focus();
    }
  }
  versionInput.addEventListener('keydown', event => {
    if (event.key === 'Enter') { event.preventDefault(); addVersion(); }
  });

  function renderMembers() {
    const list = dialog.querySelector('.project-user-list');
    list.replaceChildren();
    for (const member of selectedMembers.values()) {
      const row = projectMemberRow(member, () => { selectedMembers.delete(member.id); renderMembers(); });
      row.classList.add('selected-member');
      if (member.missing) {
        row.classList.add('member-not-found');
        row.append(element('small', 'member-error', 'Пользователь не найден'));
      }
      list.append(row);
    }
  }
  dialog.querySelector('[data-add-member]').addEventListener('click', () => {
    const input = form.elements.memberEmail;
    const email = input.value.trim().toLowerCase();
    if (!input.checkValidity() || !email) { input.reportValidity(); return; }
    if (email === user.email?.toLowerCase()) { setError(errorNode, 'Вы уже будете добавлены как руководитель.'); return; }
    selectedMembers.set(email, { id: email, name: email, role: '' });
    input.value = '';
    setError(errorNode, null);
    renderMembers();
  });
  form.addEventListener('submit', async event => {
    event.preventDefault();
    addVersion();
    if (!selectedVersions.size) { setError(errorNode, 'Укажите хотя бы одну версию.'); return; }
    const submit = form.querySelector('[type=submit]');
    submit.disabled = true;
    try {
      const project = await apiRequest('/api/v1/projects', 'POST', {
        name: form.elements.name.value.trim(), description: form.elements.description.value,
        versions: [...selectedVersions], memberEmails: [...selectedMembers.keys()]
      });
      dialog.close();
      if (onCreated) await onCreated(project);
    } catch (error) {
      const match = error.message?.match(/email\s+(.+?)\s+не найден/i);
      const missing = match ? match[1].trim().toLowerCase() : null;
      const member = missing
        ? selectedMembers.get(missing)
        : [...selectedMembers.values()].find(item => !item.missing);
      if (member) {
        member.missing = true;
        renderMembers();
      }
      setError(errorNode, error);
    }
    finally { submit.disabled = false; }
  });
  renderMembers();
}

function sortVersions(versions) {
  return [...versions].sort((a,b) => b.number.localeCompare(a.number, 'ru', { numeric: true, sensitivity: 'base' }));
}

function latestVersion(versions) {
  const released = versions.filter(version => version.status === 'RELEASED');
  released.sort((a,b) => new Date(b.releaseDate) - new Date(a.releaseDate));
  return released[0] || sortVersions(versions)[0];
}
