async function loadProject() {
  const id = new URLSearchParams(location.search).get('id');
  if (!id) return;
  const description = document.querySelector('main .heading .muted');
  const base = '/api/v1/projects/' + encodeURIComponent(id);
  try {
    const [project, versions, members] = await Promise.all(
      ['', '/versions', '/members'].map(async suffix => {
        const response = await fetch(base + suffix);
        if (!response.ok) throw new Error();
        return response.json();
      })
    );
    document.querySelector('main h1').textContent = project.name;
    description.textContent = project.description;
    const table = document.querySelector('#versions-table');
    table.hidden = versions.length === 0;
    table.previousElementSibling.hidden = versions.length > 0;
    const body = document.querySelector('#versions');
    for (const version of versions) {
      const row = body.insertRow();
      row.insertCell().textContent = version.number;
      row.insertCell().textContent = version.status === 'PLANNED' ? 'Планируется' : 'Выпущена';
    }
    const list = document.querySelector('#members');
    list.previousElementSibling.hidden = members.length > 0;
    for (const member of members) {
      const item = document.createElement('li');
      item.textContent = member.name;
      list.append(item);
    }
  } catch {
    return;
  }
}

loadProject();
