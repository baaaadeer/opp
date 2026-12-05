const list = document.querySelector('#project-list');
const errorNode = document.querySelector('#project-error');

function projectCard(project) {
  const card = element('a', 'panel project-card');
  card.href = 'project.html?id=' + encodeURIComponent(project.id);
  const title = element('div', 'project-card-top');
  const folder = element('span', 'folder-tile');
  folder.append(icon('folder'));
  const identity = element('div');
  identity.append(element('h2', 'project-card-title', project.project_name),
    element('p', 'project-card-description', project.description || 'Без описания'));
  title.append(folder, identity);

  const metrics = element('div', 'project-metrics');
  const version = element('div');
  version.append(element('small', '', 'Последняя версия'), badge(latestVersion(project.versions || [])?.number || '—', '', false));
  const open = element('div');
  const counts = project.statusCounts || {};
  const active = (counts.OPEN || 0) + (counts.IN_PROGRESS || 0) + (counts.IN_REVIEW || 0);
  open.append(element('small', '', 'Открытых тикетов'), element('strong', active >= 5 ? 'danger-count' : '', active),
    element('span', 'subtle', ' · версий ' + (project.versions || []).length));
  metrics.append(version, open);

  const bottom = element('div', 'project-card-bottom');
  const group = element('div', 'avatar-group');
  const members = project.members || [];
  for (const member of members.slice(0,4)) {
    const item = avatar(member.name, member.role, 'sm');
    item.title = member.name;
    group.append(item);
  }
  if (members.length > 4) group.append(element('span', 'avatar avatar-sm', '+' + (members.length - 4)));
  const link = element('span', 'project-open', 'Открыть');
  link.append(icon('right'));
  bottom.append(group, link);
  card.append(title, metrics, bottom);
  return card;
}

async function loadProjects() {
  setError(errorNode, null);
  try {
    const projects = await apiRequest('/api/v1/projects');
    list.replaceChildren();
    if (!projects.length) {
      const panel = element('div', 'panel');
      panel.style.gridColumn = '1 / -1';
      panel.append(emptyState('Проектов пока нет'));
      list.append(panel);
    }
    for (const project of projects) list.append(projectCard(project));
  } catch (error) { setError(errorNode, error); }
}

async function initialize() {
  const user = await sessionReady;
  if (!user) return;
  if (rolePermissions(user.role).lead) {
    document.querySelector('#projects-subtitle').textContent =
      'Проекты, в которых вы участвуете. Управляйте версиями и участниками своих проектов';
    document.querySelector('#create-project').addEventListener('click', () => openCreateProject(user, loadProjects));
  }
  await loadProjects();
}
initialize();
