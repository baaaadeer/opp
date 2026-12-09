const form = document.querySelector('#register');
const submit = form.querySelector('button[type="submit"]');
const error = document.querySelector('#register-error');

const fields = {
  name: document.querySelector('#register-name'),
  email: document.querySelector('#register-email'),
  rawRole: document.querySelector('#register-role'),
  password: document.querySelector('#register-password'),
  confirmPassword: document.querySelector('#register-confirm')
};

function setFieldError(field, message) {
  document.querySelector('#' + field.id + '-error').textContent = message;
  if (message) {
    field.setAttribute('aria-invalid', 'true');
  } else {
    field.removeAttribute('aria-invalid');
  }
}

function validate() {
  Object.values(fields).forEach(field => setFieldError(field, ''));
  error.textContent = '';

  const name = fields.name.value.trim();
  const email = fields.email.value.trim().toLowerCase();
  const rawRole = fields.rawRole.value;
  const password = fields.password.value;
  const confirmPassword = fields.confirmPassword.value;
  const invalid = [];

  function reject(field, message) {
    setFieldError(field, message);
    invalid.push(field);
  }

  if (!name || name.length > 200) {
    reject(fields.name, 'Введите имя (до 200 символов).');
  }

  if (email.length > 320 || !/^[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}$/.test(email)) {
    reject(fields.email, 'Введите корректный адрес электронной почты.');
  }

  if (!['TESTER', 'DEVELOPER', 'TEAM_LEAD'].includes(rawRole)) {
    reject(fields.rawRole, 'Выберите роль.');
  }

  if (!password.trim() || password.length < 12) {
    reject(fields.password, 'Пароль должен содержать не менее 12 символов.');
  } else if (new TextEncoder().encode(password).length > 72) {
    reject(fields.password, 'Пароль слишком длинный (максимум 72 байта UTF-8).');
  }

  if (!confirmPassword) {
    reject(fields.confirmPassword, 'Повторите пароль.');
  } else if (password !== confirmPassword) {
    reject(fields.confirmPassword, 'Пароли не совпадают.');
  }

  if (invalid.length) {
    invalid[0].focus();
    return null;
  }

  return { name, email, password, rawRole };
}

Object.values(fields).forEach(field => {
  field.addEventListener('input', () => {
    setFieldError(field, '');
    error.textContent = '';
    if (field === fields.password) setFieldError(fields.confirmPassword, '');
  });
});

form.addEventListener('submit', async event => {
  event.preventDefault();
  if (submit.disabled) return;
  const data = validate();
  if (!data) return;

  submit.disabled = true;
  submit.textContent = 'Регистрация…';
  form.setAttribute('aria-busy', 'true');
  let created = false;

  try {
    const response = await fetch('/api/v1/users', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'Accept': 'application/json' },
      credentials: 'same-origin',
      body: JSON.stringify(data)
    });

    if (response.status === 201) {
      created = true;
      location.replace('/index.html');
      return;
    }

    if (response.status === 409) {
      setFieldError(fields.email, 'Этот email уже используется.');
      fields.email.focus();
      error.textContent = 'Войдите в существующий аккаунт или укажите другой email.';
    } else if (response.status === 400) {
      error.textContent = 'Проверьте имя, email, пароль и выбранную роль.';
    } else if (response.status === 429) {
      error.textContent = 'Слишком много попыток. Повторите регистрацию позже.';
    } else if ([401, 403, 404, 405].includes(response.status)) {
      error.textContent = 'Регистрация пока недоступна. Обратитесь к тимлиду.';
    } else {
      error.textContent = 'Сервер не смог завершить регистрацию. Попробуйте позже.';
    }
  } catch {
    error.textContent = 'Не удалось получить ответ от сервера. Проверьте подключение и попробуйте войти или повторить регистрацию.';
  } finally {
    form.removeAttribute('aria-busy');
    if (!created) {
      submit.disabled = false;
      submit.textContent = 'Зарегистрироваться';
    }
  }
});
