const form = document.querySelector('#project-form');
const formError = form.querySelector('[role=alert]');
const list = document.querySelector('#project-list');
const empty = list.firstElementChild;
const submit = form.querySelector('[type=submit]');

async function loadProjects() {
  try {
    const response = await fetch('/api/v1/projects');
    if (!response.ok) throw new Error();
    const projects = await response.json();
    list.replaceChildren();
    if (!projects.length) list.append(empty);
    for (const project of projects) {
      const row = document.createElement('p');
      const link = document.createElement('a');
      link.href = 'project.html?id=' + encodeURIComponent(project.id);
      link.textContent = project.project_name;
      row.append(link);
      list.append(row);
    }
  } catch {
    return;
  }
}

async function loadMembers() {
  if (location.hash !== '#project') return;
  const select = form.elements.memberId;
  try {
    const response = await fetch('/api/v1/users');
    if (!response.ok) throw new Error();
    const members = await response.json();
    const selected = select.value;
    select.replaceChildren(new Option('Не выбрано', ''));
    for (const member of members) select.add(new Option(member.name, member.id));
    if (members.some(member => member.id === selected)) select.value = selected;
  } catch {
    return;
  }
}

form.addEventListener('invalid', () => {
  formError.textContent = 'Укажите название проекта и начальную версию, например 1.0.';
}, true);

form.addEventListener('input', () => {
  formError.textContent = '';
});

form.addEventListener('submit', async event => {
  event.preventDefault();
  formError.textContent = '';
  submit.disabled = true;
  const fields = new FormData(form);
  try {
    const response = await fetch('/api/v1/projects', {
      method: 'POST',
      headers: {'Content-Type': 'application/json'},
      body: JSON.stringify({
        name: fields.get('name').trim(),
        description: fields.get('description'),
        version: fields.get('version').trim(),
        memberId: fields.get('memberId') || null
      })
    });
    if (!response.ok) return;
    form.reset();
    location.hash = 'main';
    await loadProjects();
  } catch {
    return;
  } finally {
    submit.disabled = false;
  }
});

window.addEventListener('hashchange', loadMembers);
document.querySelector('[data-permission=createProject]').addEventListener('click',loadMembers);
loadProjects();
loadMembers();
