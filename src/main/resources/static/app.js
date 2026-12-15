const app = document.querySelector('#app');
const account = document.querySelector('#account');
const auth = '/auth';
const admin = '/admin';
const reviewer = '/reviewer/requests';
const roles = { CLIENT: 'Клиент', REVIEWER: 'Ревьюер', ADMIN: 'Администратор' };
const states = {
  DRAFT: 'Черновик', SUBMITTED: 'Отправлена', NOT_STARTED: 'Ожидает проверки',
  IN_REVIEW: 'На проверке', COMPLETED: 'Проверена', ACTIVE: 'Активна', DISABLED: 'Отключена'
};
const errors = {
  400: 'Проверьте заполнение полей.', 401: 'Сессия истекла. Войдите снова.',
  403: 'Действие недоступно. Обновите страницу и проверьте доступ.',
  404: 'Запись недоступна или удалена.', 409: 'Действие недоступно в текущем состоянии.',
  413: 'Файл превышает лимит 5 МБ.', 415: 'Расширение, формат или MIME файла не поддерживаются.',
  422: 'Файл отклонён проверкой.'
};
const eventNames = {
  LOGIN_SUCCESS: 'Вход', AUTHENTICATION_FAILED: 'Ошибка входа', ACCESS_DENIED: 'Отказ в доступе',
  USER_CREATED: 'Создан пользователь', USER_STATUS_CHANGED: 'Изменён статус пользователя',
  REQUEST_CREATED: 'Создана заявка', REQUEST_VIEWED: 'Просмотр заявки', REQUEST_UPDATED: 'Сохранён черновик',
  REQUEST_SUBMITTED: 'Отправлена заявка', REQUEST_DELETED: 'Удалена заявка', REVIEWER_ASSIGNED: 'Назначен ревьюер',
  ACCESS_LINK_ISSUED: 'Выдана ссылка', ACCESS_LINK_CONSUMED: 'Погашена ссылка',
  ACCESS_LINK_REVOKED: 'Отозвана ссылка', ACCESS_LINK_REJECTED: 'Ссылка отклонена',
  ATTACHMENT_UPLOADED: 'Загружен файл', ATTACHMENT_DOWNLOADED: 'Скачан файл',
  ATTACHMENT_DELETED: 'Удалён файл', REVIEW_STATUS_CHANGED: 'Изменён статус проверки',
  REVIEW_COMMENT_ADDED: 'Добавлен комментарий'
};
const dateFormat = new Intl.DateTimeFormat('ru', { dateStyle: 'short', timeStyle: 'short' });
const id = value => encodeURIComponent(value);
const when = value => value ? dateFormat.format(new Date(value)) : '—';

let currentUser;
let main;
let nav;

// All API strings enter the DOM as text nodes or plain control values.
function el(tag, attrs, ...children) {
  const node = document.createElement(tag);
  for (const [name, value] of Object.entries(attrs ?? {})) {
    if (value !== undefined) node.setAttribute(name, value);
  }
  for (const child of children.flat()) {
    if (child != null) node.append(child);
  }
  return node;
}

function heading(title, note) {
  return el('header', { class: 'page-header' }, el('div', {}, el('h1', {}, title),
    note && el('p', { class: 'muted' }, note)));
}

function message(text = '', error = false) {
  return el('p', { class: error ? 'message error' : 'message', role: error ? 'alert' : 'status' }, text);
}

function button(label, type = '', action) {
  const node = el('button', { type: 'button', class: ('button ' + type).trim() }, label);
  if (action) node.addEventListener('click', () => perform(node, action));
  return node;
}

function actions(...items) {
  return el('div', { class: 'actions' }, items);
}

function field(label, control, hint) {
  return el('label', { class: 'field' }, label, control, hint && el('small', {}, hint));
}

function input(name, attrs = {}) {
  return el('input', { name, ...attrs });
}

function choices(name, options, value) {
  const control = el('select', { name, required: '' }, options.map(([key, label]) => el('option', { value: key }, label)));
  if (value != null) control.value = value;
  return control;
}

function form(fields, label, action) {
  const submit = button(label, 'primary');
  submit.type = 'submit';
  const node = el('form', {}, fields, actions(submit));
  node.addEventListener('submit', async event => {
    event.preventDefault();
    if (node.dataset.pending) return;
    node.dataset.pending = 'true';
    try {
      await perform(event.submitter ?? submit, () => action(Object.fromEntries(new FormData(node)), event.submitter));
    } finally {
      delete node.dataset.pending;
    }
  });
  return node;
}

function table(columns, rows, empty) {
  if (!rows.length) return el('div', { class: 'panel' }, el('p', { class: 'empty' }, empty));
  return el('div', { class: 'panel table-wrap' }, el('table', {},
    el('thead', {}, el('tr', {}, columns.map(title => el('th', { scope: 'col' }, title)))),
    el('tbody', {}, rows.map(row => el('tr', {}, row.map(cell => el('td', {}, cell)))))));
}

function panel(title, ...children) {
  return el('section', { class: 'panel stack' }, el('h2', {}, title), children);
}

function facts(entries) {
  return el('dl', { class: 'facts' }, entries.map(([label, text]) =>
    el('div', {}, el('dt', {}, label), el('dd', {}, text || '—'))));
}

function status(value) {
  const good = ['ACTIVE', 'COMPLETED', 'SUBMITTED'].includes(value);
  return el('span', { class: good ? 'pill good' : 'pill' }, states[value] ?? value ?? '—');
}

function collapsible(title, body) {
  return el('details', { class: 'panel' }, el('summary', {}, title), body);
}

class ApiError extends Error {
  constructor(status, text) {
    super(text ?? errors[status] ?? 'Сервер не смог выполнить запрос.');
    this.status = status;
  }
}

async function api(path, { method = 'GET', body } = {}) {
  const headers = { Accept: 'application/json' };
  if (method !== 'GET') {
    // Spring may replace the CSRF token when the session changes.
    const csrf = await api(auth + '/csrf');
    headers[csrf.headerName] = csrf.token;
  }
  if (body && !(body instanceof FormData || body instanceof URLSearchParams)) {
    headers['Content-Type'] = 'application/json';
    body = JSON.stringify(body);
  }
  const response = await fetch('/api/v1' + path, { method, headers, body, cache: 'no-store' });
  if (!response.ok) throw new ApiError(response.status);
  if (response.status !== 204) return response.json();
}

function showError(error, host) {
  if (error.status === 401 && currentUser) {
    showLogin('', error.message);
  } else {
    host.prepend(message(error instanceof TypeError ? 'Не удалось связаться с сервером.' : error.message, true));
  }
}

async function perform(control, action) {
  const host = control.closest('form, .panel, .page, .account') ?? app;
  if (control.disabled) return;
  host.querySelector(':scope > .message.error')?.remove();
  control.disabled = true;
  try {
    await action();
  } catch (error) {
    showError(error, host);
  } finally {
    control.disabled = false;
  }
}

function openPage(title, load, note) {
  const target = el('section', { class: 'page' }, heading(title, note));
  main.replaceChildren(target);
  target.append(el('p', { class: 'muted', role: 'status' }, 'Загрузка…'));
  return (async () => {
    try {
      const content = await load(target);
      if (target.isConnected) target.replaceChildren(heading(title, note), ...content);
    } catch (error) {
      if (target.isConnected) {
        target.replaceChildren(heading(title, note));
        showError(error, target);
        if (target.isConnected) target.append(actions(button('Повторить', '', () => openPage(title, load, note))));
      }
    }
  })();
}

function showLogin(initialToken = '', feedback = '') {
  currentUser = null;
  account.replaceChildren();
  app.className = 'shell shell-login';
  const box = el('section', { class: 'panel stack login-panel' });
  app.replaceChildren(box);

  function choose(mode) {
    const byLink = mode === 'link';
    const loginTab = button('По паролю', 'ghost', () => choose('password'));
    const linkTab = button('По ссылке', 'ghost', () => choose('link'));
    loginTab.setAttribute('aria-pressed', String(!byLink));
    linkTab.setAttribute('aria-pressed', String(byLink));
    let loginForm;

    if (byLink) {
      const tokenInput = input('token', { required: '', autocomplete: 'off', spellcheck: 'false' });
      tokenInput.value = initialToken;
      loginForm = form([field('Одноразовая ссылка или код', tokenInput)], 'Открыть заявку', async data => {
        const supplied = data.token.trim();
        const token = /^[\w-]{43}$/.test(supplied)
          ? supplied : new URLSearchParams(supplied.split('#')[1]).get('token');
        if (!token || !/^[\w-]{43}$/.test(token)) throw new Error('Вставьте одноразовую ссылку или код из неё.');
        try {
          await api(auth + '/access-link', { method: 'POST', body: { token } });
        } catch (error) {
          if (error.status === 401) throw new Error('Ссылка недействительна, уже использована или просрочена.');
          throw error;
        }
        tokenInput.value = '';
        initialToken = '';
        await session();
      });
    } else {
      loginForm = form([
        field('Email', input('email', { type: 'email', required: '', autocomplete: 'username' })),
        field('Пароль', input('password', { type: 'password', required: '', autocomplete: 'current-password' }))
      ], 'Войти', async data => {
        try {
          await api(auth + '/login', { method: 'POST', body: new URLSearchParams(data) });
        } catch (error) {
          if (error.status === 401) throw new Error('Неверный email или пароль.');
          throw error;
        }
        await session();
      });
    }

    box.replaceChildren(heading(byLink ? 'Доступ к заявке' : 'Вход'),
      el('div', { class: 'tabs', role: 'group', 'aria-label': 'Способ входа' }, loginTab, linkTab), loginForm);
    if (feedback) loginForm.prepend(message(feedback, true));
  }

  choose(initialToken ? 'link' : 'password');
}

async function session() {
  currentUser = await api(auth + '/me');
  account.replaceChildren(
    el('div', {}, el('div', { class: 'account-name' }, currentUser.displayName),
      el('div', { class: 'muted' }, roles[currentUser.role])),
    button('Выйти', '', async () => {
      await api(auth + '/logout', { method: 'POST' });
      showLogin();
    })
  );

  if (currentUser.role === 'CLIENT') {
    app.className = 'shell shell-client';
    main = el('div', {});
    app.replaceChildren(main);
    return client();
  }

  if (currentUser.role === 'REVIEWER') {
    app.className = 'shell shell-client';
    main = el('div', {});
    app.replaceChildren(main);
    return reviewerRequests();
  }

  app.className = 'shell';
  nav = el('nav', { class: 'workspace-nav', 'aria-label': 'Разделы' });
  main = el('div', {});
  app.replaceChildren(el('div', { class: 'workspace' }, nav, main));
  const pages = [['Заявки', adminRequests], ['Пользователи', adminUsers], ['Журнал', adminAudit]];

  for (const [label, load] of pages) {
    const tab = button(label, 'ghost', () => {
      for (const sibling of nav.children) sibling.removeAttribute('aria-current');
      tab.setAttribute('aria-current', 'page');
      return load();
    });
    nav.append(tab);
  }
  nav.firstElementChild.setAttribute('aria-current', 'page');
  return pages[0][1]();
}

function requestFacts(request) {
  return facts([['Тема', request.subject], ['Краткое описание', request.summary], ['Подробности', request.details]]);
}

function fileList(path, files, remove) {
  if (!files.length) return el('p', { class: 'empty' }, 'Вложений пока нет.');
  return el('ul', { class: 'list' }, files.map(file => {
    const url = path + '/attachments/' + id(file.id);
    const link = el('a', { href: '/api/v1' + url }, file.filename);
    const size = file.size < 1024 ? file.size + ' Б'
      : new Intl.NumberFormat('ru', { maximumFractionDigits: 1 }).format(file.size / 1024) + ' КБ';
    return el('li', { class: 'between' },
      el('div', {}, link, el('div', { class: 'small muted' }, size)),
      remove && button('Удалить', 'danger', async () => {
        if (!confirm('Удалить вложение?')) return;
        await api(url, { method: 'DELETE' });
        await remove();
      }));
  }));
}

function client() {
  const path = '/client/requests/' + id(currentUser.requestId);
  return openPage('Моя заявка', async area => {
    let request = await api(path);
    let step = 0;
    const steps = ['Описание', 'Вложения', 'Проверка'];
    const content = el('div', { class: 'stack' });
    const loadFiles = () => api(path + '/attachments');

    function navigate(next) {
      step = next;
      return render();
    }

    async function render() {
      if (request.submissionStatus === 'SUBMITTED') {
        content.replaceChildren(
          panel('Заявка отправлена', el('div', { class: 'between' }, status(request.reviewStatus), when(request.submittedAt)),
            requestFacts(request)),
          panel('Вложения', fileList(path, await loadFiles()))
        );
        return;
      }

      const progress = el('ol', { class: 'steps', 'aria-label': 'Шаги заявки' }, steps.map((label, index) =>
        el('li', { 'aria-current': index === step ? 'step' : undefined }, label)));

      if (step === 0) {
        const subject = input('subject', { maxlength: 120, required: '' });
        const summary = el('textarea', { name: 'summary', maxlength: 500, required: '', rows: 3 });
        const details = el('textarea', { name: 'details', maxlength: 5000, required: '', rows: 5 });
        subject.value = request.subject ?? '';
        summary.value = request.summary ?? '';
        details.value = request.details ?? '';

        const draft = form([
          field('Тема', subject),
          field('Краткое описание', summary),
          field('Подробности', details)
        ], 'Далее', async (data, submitter) => {
          const saveOnly = submitter?.hasAttribute('formnovalidate');
          for (const key of Object.keys(data)) data[key] = data[key].trim();
          if (!saveOnly && Object.values(data).some(value => !value)) throw new Error('Заполните все поля перед переходом.');
          request = await api(path, { method: 'PUT', body: data });
          if (saveOnly) {
            draft.querySelector('.saved')?.remove();
            const saved = message('Черновик сохранён.');
            saved.classList.add('saved');
            draft.append(saved);
          } else {
            await navigate(1);
          }
        });
        const save = button('Сохранить черновик');
        save.type = 'submit';
        save.formNoValidate = true;
        draft.lastElementChild.append(save);

        content.replaceChildren(progress, panel('Описание заявки', draft), actions(button('Удалить черновик', 'danger ghost', async () => {
          if (!confirm('Удалить черновик вместе с вложениями?')) return;
          await api(path, { method: 'DELETE' });
          area.replaceChildren(heading('Черновик удалён'));
        })));
        return;
      }

      const files = await loadFiles();
      if (step === 1) {
        const fileInput = input('file', { type: 'file', accept: '.pdf,.jpg,.jpeg,.png', required: '' });
        const upload = form([field('Добавить файл', fileInput)], 'Загрузить', async () => {
          const file = fileInput.files[0];
          if (file.size > 5 * 1024 * 1024) throw new ApiError(413);
          const data = new FormData();
          data.set('file', file);
          await api(path + '/attachments', { method: 'POST', body: data });
          await render();
        });
        content.replaceChildren(progress, panel('Вложения',
          el('p', { class: 'muted' }, 'PDF, JPEG, PNG. До 5 файлов, не больше 5 МБ каждый.'),
          fileList(path, files, render),
          files.length < 5 ? upload : el('p', { class: 'muted' }, 'Загружено 5 из 5 файлов.')),
        actions(button('Назад', '', () => navigate(0)), button('Далее', 'primary', () => navigate(2))));
        return;
      }

      content.replaceChildren(progress, panel('Проверьте заявку', requestFacts(request)),
        panel('Вложения', fileList(path, files)),
        el('p', { class: 'muted' }, 'После отправки заявку и вложения изменить нельзя.'),
        actions(button('Назад', '', () => navigate(1)), button('Подтвердить и отправить', 'primary', async () => {
          request = await api(path + '/submit', { method: 'POST' });
          await render();
        })));
    }

    await render();
    return [content];
  }, 'Добавляйте только синтетические данные и файлы.');
}

function reviewerRequests() {
  return openPage('Назначенные заявки', async () => {
    const requests = await api(reviewer);
    return [table(['Тема', 'Клиент', 'Статус', 'Отправлена', ''], requests.map(request => [
      el('span', { class: 'primary-cell' }, request.subject), request.clientName, status(request.reviewStatus),
      when(request.submittedAt), button('Открыть', '', () => review(request.id))
    ]), 'Назначенных заявок пока нет.')];
  });
}

function review(requestId) {
  const path = reviewer + '/' + id(requestId);
  return openPage('Проверка заявки', async () => {
    const [request, files, comments] = await Promise.all([
      api(path), api(path + '/attachments'), api(path + '/comments')
    ]);
    const next = { NOT_STARTED: ['IN_REVIEW', 'Начать проверку'], IN_REVIEW: ['COMPLETED', 'Завершить проверку'] };
    const transition = next[request.reviewStatus];
    const change = transition && button(transition[1], 'primary', async () => {
      await api(path + '/review-status', { method: 'PUT', body: { status: transition[0] } });
      await review(requestId);
    });
    const editor = form([field('Новый комментарий', el('textarea', {
      name: 'body', maxlength: 2000, required: '', rows: 3
    }))], 'Добавить', async data => {
      if (!data.body.trim()) throw new Error('Введите текст комментария.');
      await api(path + '/comments', { method: 'POST', body: data });
      await review(requestId);
    });

    return [
      actions(button('← К заявкам', '', reviewerRequests), status(request.reviewStatus), change),
      panel('Заявка', facts([['Клиент', request.client.displayName], ['Отправлена', when(request.submittedAt)]]),
        requestFacts(request)),
      panel('Вложения', fileList(path, files)),
      panel('Служебные комментарии', comments.length
        ? el('ul', { class: 'list' }, comments.map(comment => el('li', {},
            el('div', { class: 'between' }, el('strong', {}, comment.authorName),
              el('span', { class: 'small muted' }, when(comment.createdAt))),
            el('p', { class: 'comment' }, comment.body))))
        : el('p', { class: 'empty' }, 'Комментариев пока нет.'), editor)
    ];
  });
}

function activeChoices(users, role) {
  return users.filter(user => user.role === role && user.status === 'ACTIVE')
    .map(user => [user.id, user.displayName + ' · ' + user.email]);
}

function adminRequests() {
  return openPage('Заявки', async () => {
    const [requests, users] = await Promise.all([api(admin + '/requests'), api(admin + '/users')]);
    const clients = activeChoices(users, 'CLIENT');
    const reviewers = activeChoices(users, 'REVIEWER');
    const create = clients.length && reviewers.length
      ? form([field('Клиент', choices('clientId', clients)), field('Ревьюер', choices('reviewerId', reviewers))],
          'Создать черновик', async data => {
            const request = await api(admin + '/requests', { method: 'POST', body: data });
            await adminRequest(request.id);
          })
      : el('p', { class: 'muted' }, 'Создайте активного клиента и ревьюера в разделе «Пользователи».');

    return [collapsible('Новая заявка', create), table(['Тема', 'Клиент', 'Ревьюер', 'Статус', ''], requests.map(request => [
      el('span', { class: 'primary-cell' }, request.subject || 'Без темы'),
      request.client.displayName, request.reviewer.displayName,
      status(request.submissionStatus === 'SUBMITTED' ? request.reviewStatus : request.submissionStatus),
      button('Открыть', '', () => adminRequest(request.id))
    ]), 'Заявок пока нет.')];
  });
}

function adminRequest(requestId) {
  const path = admin + '/requests/' + id(requestId);
  return openPage('Заявка', async () => {
    const [request, users] = await Promise.all([api(path), api(admin + '/users')]);
    const options = activeChoices(users, 'REVIEWER');
    const assignment = options.length ? form([
      field('Назначенный ревьюер', choices('reviewerId', options,
        options.some(([key]) => key === request.reviewer.id) ? request.reviewer.id : undefined))
    ], 'Назначить', async data => {
      await api(path + '/reviewer', { method: 'PUT', body: data });
      await adminRequest(requestId);
    }) : el('p', { class: 'muted' }, 'Нет активных ревьюеров.');

    const receipt = el('div', { class: 'stack' });
    const grantInput = input('grantId', {
      required: '', spellcheck: 'false',
      pattern: '[a-fA-F0-9]{8}-[a-fA-F0-9]{4}-[a-fA-F0-9]{4}-[a-fA-F0-9]{4}-[a-fA-F0-9]{12}'
    });
    const revoke = form([field('ID ссылки', grantInput)], 'Отозвать', async data => {
      await api(path + '/access-links/' + id(data.grantId), { method: 'DELETE' });
      if (receipt.dataset.grant === data.grantId) receipt.replaceChildren();
      grantInput.value = '';
      revoke.querySelector(':scope > [role="status"]')?.remove();
      revoke.append(message('Ссылка отозвана.'));
    });
    const issue = button('Выдать ссылку', 'primary', async () => {
      const grant = await api(path + '/access-links', { method: 'POST' });
      const url = new URL('/', location.origin);
      url.hash = new URLSearchParams({ token: grant.token }).toString();
      const linkInput = input('issuedLink', { readonly: '', spellcheck: 'false' });
      linkInput.value = url.href;
      grantInput.value = grant.grantId;
      receipt.dataset.grant = grant.grantId;
      receipt.replaceChildren(field('Ссылка для клиента', linkInput, 'Действует до ' + when(grant.expiresAt)),
        actions(button('Копировать', '', async () => {
          linkInput.select();
          if (!navigator.clipboard) return;
          try {
            await navigator.clipboard.writeText(linkInput.value);
            receipt.querySelector(':scope > [role="status"]')?.remove();
            receipt.append(message('Ссылка скопирована.'));
          } catch {
            // The selected URL can still be copied with the browser shortcut.
          }
        })));
    });

    return [
      actions(button('← К заявкам', '', adminRequests), status(request.submissionStatus),
        request.submissionStatus === 'SUBMITTED' ? status(request.reviewStatus) : null),
      panel('Данные заявки', facts([
        ['ID', request.id], ['Клиент', request.client.displayName], ['Создана', when(request.createdAt)]
      ]), requestFacts(request)),
      panel('Ревьюер', assignment),
      panel('Доступ клиента', actions(issue), receipt, collapsible('Отозвать неиспользованную ссылку', revoke)),
      actions(button('Удалить заявку', 'danger', async () => {
        if (!confirm('Удалить заявку и её материалы?')) return;
        await api(path, { method: 'DELETE' });
        await adminRequests();
      }))
    ];
  });
}

function adminUsers() {
  return openPage('Пользователи', async () => {
    const path = admin + '/users';
    const users = await api(path);
    const role = choices('role', Object.entries(roles));
    const password = input('password', { type: 'password', autocomplete: 'new-password' });
    const passwordField = field('Пароль', password, 'От 12 символов, до 72 байт UTF-8.');
    function togglePassword() {
      passwordField.hidden = role.value === 'CLIENT';
      password.disabled = passwordField.hidden;
      password.required = !password.disabled;
    }
    role.addEventListener('change', togglePassword);
    togglePassword();

    const create = form([
      el('div', { class: 'fields-pair' },
        field('Имя', input('displayName', { required: '', maxlength: 255 })),
        field('Email', input('email', { type: 'email', required: '', maxlength: 254 }))),
      el('div', { class: 'fields-pair' }, field('Роль', role), passwordField)
    ], 'Создать пользователя', async data => {
      if (data.role !== 'CLIENT') {
        if ([...data.password].length < 12) throw new Error('Пароль должен содержать не меньше 12 символов.');
        if (new TextEncoder().encode(data.password).length > 72) {
          throw new Error('Пароль должен занимать не больше 72 байт UTF-8.');
        }
      }
      await api(path, { method: 'POST', body: data });
      await adminUsers();
    });

    return [collapsible('Новый пользователь', create), table(['Имя', 'Email', 'Роль', 'Статус', ''], users.map(user => [
      el('span', { class: 'primary-cell' }, user.displayName), user.email, roles[user.role], status(user.status),
      button(user.status === 'ACTIVE' ? 'Отключить' : 'Включить', '', async () => {
        const active = user.status === 'ACTIVE';
        if (active && !confirm('Отключить учётную запись?')) return;
        await api(path + '/' + id(user.id) + '/status', { method: 'PUT', body: { status: active ? 'DISABLED' : 'ACTIVE' } });
        await adminUsers();
      })
    ]), 'Пользователей пока нет.')];
  });
}

function adminAudit() {
  return openPage('Журнал событий', async () => {
    const events = await api(admin + '/audit-events');
    return [actions(button('Обновить', '', adminAudit)), table(['Время', 'Событие', 'Участник', 'Объект', 'Детали'],
      events.map(event => [
        when(event.occurredAt), eventNames[event.eventType] ?? event.eventType,
        el('div', {}, roles[event.actorRole] ?? '—',
          event.actorUserId && el('div', { class: 'identifier muted' }, event.actorUserId)),
        el('div', {}, event.targetType, event.targetId && el('div', { class: 'identifier muted' }, event.targetId)),
        event.details ?? '—'
      ]), 'Событий пока нет.')];
  }, 'Последние 500 событий');
}

function openIncomingLink() {
  const token = new URLSearchParams(location.hash.slice(1)).get('token');
  if (!token) return false;
  // A mail preview must not redeem the token. Keep it in memory until explicit confirmation.
  history.replaceState(null, '', location.pathname + location.search);
  showLogin(token);
  return true;
}

async function start() {
  if (openIncomingLink()) return;
  try {
    await session();
  } catch (error) {
    showLogin('', error.status === 401 ? '' : 'Не удалось проверить сессию. Попробуйте войти снова.');
  }
}

window.addEventListener('hashchange', openIncomingLink);
start();
