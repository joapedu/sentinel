/*
 * SENTINEL — interface web do protótipo (Entrega 3, IMD0401).
 * JavaScript puro, sem build: cada tela chama uma função do catálogo da Etapa 3 pela API REST.
 *   Entrar/Cadastrar ............ A1, A2 (A3 = Sair)
 *   Meus projetos ............... C6, A4
 *   Projeto › Busca ............. C1 (tela principal)
 *   Projeto › Decisão ........... C2, A8, A9
 *   Projeto › Nova decisão ...... A7 (com seletor de eventos, C4)
 *   Projeto › Linha do tempo .... C3
 *   Projeto › Eventos ........... C4, A5, A6
 *   Projeto › Pendências ........ C5
 */
(function () {
  "use strict";

  const API = "/api/v1";
  const app = document.getElementById("app");
  const toastEl = document.getElementById("toast");
  const EVENT_LABEL = { ISSUE: "Issue", PULL_REQUEST: "Pull request", COMMIT: "Commit" };
  const ACTION_LABEL = {
    PROJETO_CRIADO: "Projeto criado",
    REPOSITORIO_VINCULADO: "Repositório vinculado",
    REPOSITORIO_SINCRONIZADO: "Repositório sincronizado",
    FALHA_SINCRONIZACAO: "Falha na sincronização",
    DECISAO_REGISTRADA: "Decisão registrada",
    DECISAO_ALTERADA: "Decisão alterada",
    EVENTO_VINCULADO: "Evento vinculado",
  };

  // ---------------------------------------------------------------- sessão
  const session = {
    get token() { return sessionStorage.getItem("sentinel.token"); },
    get refresh() { return sessionStorage.getItem("sentinel.refresh"); },
    get user() {
      try { return JSON.parse(sessionStorage.getItem("sentinel.user") || "null"); } catch (e) { return null; }
    },
    save(data) {
      sessionStorage.setItem("sentinel.token", data.accessToken);
      sessionStorage.setItem("sentinel.refresh", data.refreshToken);
      sessionStorage.setItem("sentinel.user", JSON.stringify(data.user));
    },
    clear() { sessionStorage.clear(); },
  };

  // ---------------------------------------------------------------- utilitários
  function esc(value) {
    return String(value == null ? "" : value)
      .replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;").replace(/'/g, "&#39;");
  }

  /** Trecho da busca: escapa tudo e devolve apenas as marcas <mark> geradas pelo ts_headline. */
  function snippet(value) {
    return esc(value).replace(/&lt;mark&gt;/g, "<mark>").replace(/&lt;\/mark&gt;/g, "</mark>");
  }

  function fmtDate(value) {
    if (!value) return "—";
    const d = new Date(value);
    return isNaN(d) ? esc(value) : d.toLocaleString("pt-BR", { dateStyle: "short", timeStyle: "short" });
  }

  function fmtDay(value) {
    if (!value) return "—";
    const [y, m, d] = String(value).split("-");
    return `${d}/${m}/${y}`;
  }

  function toast(message, ok) {
    toastEl.textContent = message;
    toastEl.className = ok ? "toast ok" : "toast";
    toastEl.hidden = false;
    clearTimeout(toast.timer);
    toast.timer = setTimeout(() => { toastEl.hidden = true; }, 5000);
  }

  async function api(path, options = {}) {
    const headers = { Accept: "application/json, application/problem+json" };
    if (options.body !== undefined) headers["Content-Type"] = "application/json";
    if (session.token) headers.Authorization = "Bearer " + session.token;
    const response = await fetch(API + path, {
      method: options.method || "GET",
      headers,
      body: options.body !== undefined ? JSON.stringify(options.body) : undefined,
    });
    if (response.status === 204) return null;
    const data = await response.json().catch(() => null);
    if (!response.ok) {
      if (response.status === 401 && !path.startsWith("/auth/")) {
        session.clear();
        location.hash = "#/login";
      }
      const detail = data && (data.detail || data.title);
      const params = data && data.invalidParams ? " (" + data.invalidParams.map((p) => p.name + ": " + p.reason).join("; ") + ")" : "";
      throw new Error((detail || "Erro " + response.status) + params);
    }
    return data;
  }

  function qs(params) {
    const search = new URLSearchParams();
    Object.entries(params).forEach(([k, v]) => { if (v !== undefined && v !== null && v !== "") search.set(k, v); });
    const s = search.toString();
    return s ? "?" + s : "";
  }

  function render(html) { app.innerHTML = html; }

  function onSubmit(id, handler) {
    const form = document.getElementById(id);
    if (!form) return;
    form.addEventListener("submit", async (event) => {
      event.preventDefault();
      const button = form.querySelector("button[type=submit]");
      if (button) button.disabled = true;
      try {
        await handler(new FormData(form), form);
      } catch (error) {
        toast(error.message);
      } finally {
        if (button) button.disabled = false;
      }
    });
  }

  function badge(type) { return `<span class="badge ${esc(type)}">${esc(EVENT_LABEL[type] || type)}</span>`; }

  function pager(page, totalPages, onChange) {
    if (totalPages <= 1) return "";
    setTimeout(() => {
      document.querySelectorAll("[data-page]").forEach((b) =>
        b.addEventListener("click", () => onChange(Number(b.dataset.page))));
    });
    return `<div class="pager">
      <button class="secondary" data-page="${page - 1}" ${page <= 0 ? "disabled" : ""}>Anterior</button>
      <span class="meta">página ${page + 1} de ${totalPages}</span>
      <button class="secondary" data-page="${page + 1}" ${page + 1 >= totalPages ? "disabled" : ""}>Próxima</button>
    </div>`;
  }

  function updateHeader() {
    const user = session.user;
    document.getElementById("user-nav").hidden = !user;
    document.getElementById("user-name").textContent = user ? user.name || user.email : "";
  }

  document.getElementById("logout").addEventListener("click", async () => {
    try {
      if (session.refresh) await api("/auth/logout", { method: "POST", body: { refreshToken: session.refresh } });
    } catch (e) { /* a sessão local é descartada de qualquer forma */ }
    session.clear();
    updateHeader();
    location.hash = "#/login";
  });

  // ---------------------------------------------------------------- A1, A2 — entrar e cadastrar
  function loginView() {
    render(`
      <h1>Bem-vindo ao SENTINEL</h1>
      <p class="subtitle">Recupere o porquê de cada decisão técnica sem procurar em issues, PRs e commits.</p>
      <div class="grid">
        <form id="login-form" class="card">
          <h3>Entrar</h3>
          <label>Email<input name="email" type="email" required autocomplete="username"></label>
          <label>Senha<input name="password" type="password" required minlength="12" autocomplete="current-password"></label>
          <p><button type="submit">Entrar</button></p>
        </form>
        <form id="register-form" class="card">
          <h3>Criar conta</h3>
          <label>Nome<input name="name" minlength="2" maxlength="100"></label>
          <label>Email<input name="email" type="email" required></label>
          <label>Senha (mín. 12 caracteres)<input name="password" type="password" required minlength="12" autocomplete="new-password"></label>
          <p><button type="submit">Cadastrar</button></p>
        </form>
      </div>`);
    onSubmit("login-form", async (data) => {
      session.save(await api("/auth/login", { method: "POST", body: { email: data.get("email"), password: data.get("password") } }));
      updateHeader();
      location.hash = "#/projects";
    });
    onSubmit("register-form", async (data) => {
      const body = { email: data.get("email"), password: data.get("password") };
      if (data.get("name")) body.name = data.get("name");
      session.save(await api("/auth/register", { method: "POST", body }));
      updateHeader();
      location.hash = "#/projects";
    });
  }

  // ---------------------------------------------------------------- C6, A4 — meus projetos
  async function projectsView() {
    const page = await api("/projects" + qs({ size: 50 }));
    const cards = page.items.map((p) => `
      <a class="card" href="#/p/${p.id}/search" style="display:block;text-decoration:none;color:inherit">
        <h3>${esc(p.name)}</h3>
        <p class="meta">${esc(p.description || "Sem descrição")}</p>
        <p class="meta">${p.repositoryCount} repositório(s) · ${p.decisionCount} decisão(ões)</p>
        <p class="meta">${p.repositories.map((r) => esc(r.fullName)).join(", ")}</p>
      </a>`).join("");
    render(`
      <h1>Meus projetos</h1>
      <p class="subtitle">Escolha um projeto ou cadastre um novo.</p>
      <div class="grid">${cards || '<p class="empty">Nenhum projeto ainda.</p>'}</div>
      <h2>Novo projeto</h2>
      <form id="project-form" class="card">
        <div class="row">
          <div><label>Nome<input name="name" required minlength="3" maxlength="120"></label></div>
          <div><label>Repositório público (owner/repo, opcional)<input name="githubRepo" placeholder="joapedu/sentinel"></label></div>
        </div>
        <label>Descrição<textarea name="description" maxlength="1000"></textarea></label>
        <p><button type="submit">Cadastrar projeto</button></p>
      </form>`);
    onSubmit("project-form", async (data) => {
      const body = { name: data.get("name"), description: data.get("description") || null };
      if (data.get("githubRepo")) body.githubRepo = data.get("githubRepo").trim();
      const project = await api("/projects", { method: "POST", body });
      toast("Projeto criado.", true);
      location.hash = `#/p/${project.id}/events`;
    });
  }

  // ---------------------------------------------------------------- moldura do projeto
  async function projectFrame(projectId, tab, inner) {
    const project = await api(`/projects/${projectId}`);
    const tabs = [
      ["search", "Busca"], ["new", "Nova decisão"], ["timeline", "Linha do tempo"],
      ["events", "Eventos e repositórios"], ["pending", "Pendências"],
    ].map(([key, label]) => `<a href="#/p/${projectId}/${key}" class="${key === tab ? "active" : ""}">${label}</a>`).join("");
    render(`
      <p class="meta"><a href="#/projects">← Meus projetos</a></p>
      <h1>${esc(project.name)}</h1>
      <p class="subtitle">${project.repositoryCount} repositório(s) · ${project.decisionCount} decisão(ões)</p>
      <nav class="tabs">${tabs}</nav>
      <section id="tab"></section>`);
    await inner(document.getElementById("tab"), project);
  }

  // ---------------------------------------------------------------- C1 — busca (tela principal)
  async function searchTab(el, project, params) {
    el.innerHTML = `
      <form id="search-form" class="card">
        <div class="row">
          <div style="flex:3 1 240px"><label>Palavra-chave<input name="q" required minlength="2" maxlength="100" value="${esc(params.q || "")}" placeholder="ex.: cache, banco, autenticação"></label></div>
          <div><label>Ligada a<select name="eventType">
            <option value="">qualquer evento</option>
            <option value="ISSUE">Issue</option><option value="PULL_REQUEST">Pull request</option><option value="COMMIT">Commit</option>
          </select></label></div>
          <div><label>De<input name="from" type="date" value="${esc(params.from || "")}"></label></div>
          <div><label>Até<input name="to" type="date" value="${esc(params.to || "")}"></label></div>
          <div class="shrink"><button type="submit">Buscar</button></div>
        </div>
      </form>
      <div id="results"></div>`;
    el.querySelector("[name=eventType]").value = params.eventType || "";

    async function run(page) {
      const query = { q: params.q, eventType: params.eventType, from: params.from, to: params.to, page, size: 10 };
      const result = await api(`/projects/${project.id}/decisions/search` + qs(query));
      document.getElementById("results").innerHTML = result.items.length
        ? `<p class="meta">${result.totalElements} decisão(ões) encontrada(s)</p>` + result.items.map((d) => `
            <a class="card" href="#/p/${project.id}/decision/${d.id}" style="display:block;text-decoration:none;color:inherit">
              <h3>${esc(d.title)}</h3>
              <p>${snippet(d.snippet)}</p>
              <p class="meta">${fmtDay(d.decisionDate)} · ${d.linkedEvents} evento(s) ligado(s)</p>
            </a>`).join("") + pager(result.page, result.totalPages, (p) => run(p).catch((e) => toast(e.message)))
        : '<p class="empty">Nenhuma decisão fala desse assunto.</p>';
    }

    onSubmit("search-form", async (data) => {
      params = { q: data.get("q"), eventType: data.get("eventType"), from: data.get("from"), to: data.get("to") };
      await run(0);
    });
    if (params.q) await run(0);
  }

  // ---------------------------------------------------------------- C2, A8, A9 — decisão
  async function decisionTab(el, project, decisionId) {
    const ctx = await api(`/projects/${project.id}/decisions/${decisionId}/context`);
    const d = ctx.decision;
    const groups = Object.entries(ctx.events).map(([type, events]) => `
      <h2>${badge(type)} ${events.length}</h2>
      ${events.length ? events.map((e) => `
        <div class="card">
          <strong>${type === "COMMIT" ? esc(e.externalId.slice(0, 7)) : "#" + esc(e.externalId)}</strong> ${esc(e.title)}
          <p class="meta">${esc(e.repository)} · ${esc(e.author || "")} · ${fmtDate(e.occurredAt)} ${e.state ? "· " + esc(e.state) : ""}
          ${e.url ? ` · <a href="${esc(e.url)}" target="_blank" rel="noopener">abrir no GitHub</a>` : ""}</p>
        </div>`).join("") : '<p class="meta">Nenhum.</p>'}`).join("");
    el.innerHTML = `
      <div class="card">
        <h3>${esc(d.title)}</h3>
        <p class="meta">${esc(d.status)} · ${esc(d.author)} · ${fmtDay(d.decisionDate)}</p>
        <h2>Contexto</h2><p>${esc(d.context || "—")}</p>
        <h2>Justificativa</h2><p>${esc(d.description)}</p>
      </div>
      ${groups}
      <h2>Vincular evento</h2>
      <form id="link-form" class="card"><div class="row">
        <div style="flex:3 1 240px"><label>Evento<select name="eventId" id="link-select"></select></label></div>
        <div class="shrink"><button type="submit">Vincular</button></div>
      </div></form>
      <h2>Editar</h2>
      <form id="edit-form" class="card">
        <label>Título<input name="title" minlength="5" maxlength="200" value="${esc(d.title)}"></label>
        <label>Contexto<textarea name="context" maxlength="5000">${esc(d.context || "")}</textarea></label>
        <label>Justificativa<textarea name="description" minlength="10" maxlength="5000">${esc(d.description)}</textarea></label>
        <p><button type="submit">Salvar alterações</button></p>
      </form>`;

    const linked = new Set(Object.values(ctx.events).flat().map((e) => e.id));
    const events = await api(`/projects/${project.id}/events` + qs({ size: 50 }));
    document.getElementById("link-select").innerHTML = events.items
      .filter((e) => !linked.has(e.id))
      .map((e) => `<option value="${e.id}">${esc(EVENT_LABEL[e.type])} ${esc(e.externalId.slice(0, 10))} — ${esc(e.title)}</option>`)
      .join("") || "<option value=''>Nenhum evento disponível</option>";

    onSubmit("link-form", async (data) => {
      if (!data.get("eventId")) return;
      await api(`/projects/${project.id}/decisions/${decisionId}/events`, { method: "POST", body: { eventId: data.get("eventId") } });
      toast("Evento vinculado.", true);
      await decisionTab(el, project, decisionId);
    });
    onSubmit("edit-form", async (data) => {
      const body = {};
      if (data.get("title") !== d.title) body.title = data.get("title");
      if (data.get("context") !== (d.context || "")) body.context = data.get("context");
      if (data.get("description") !== d.description) body.description = data.get("description");
      if (!Object.keys(body).length) { toast("Nada mudou."); return; }
      await api(`/projects/${project.id}/decisions/${decisionId}`, { method: "PATCH", body });
      toast("Decisão alterada; o texto anterior ficou na linha do tempo.", true);
      await decisionTab(el, project, decisionId);
    });
  }

  // ---------------------------------------------------------------- A7 — nova decisão
  async function newDecisionTab(el, project) {
    const events = await api(`/projects/${project.id}/events` + qs({ size: 50 }));
    const options = events.items.map((e) => `
      <label><input type="checkbox" name="eventIds" value="${e.id}"> ${badge(e.type)}
        ${e.type === "COMMIT" ? esc(e.externalId.slice(0, 7)) : "#" + esc(e.externalId)} ${esc(e.title)}</label>`).join("");
    const today = new Date().toISOString().slice(0, 10);
    el.innerHTML = `
      <form id="decision-form" class="card">
        <label>Título<input name="title" required minlength="5" maxlength="200"></label>
        <label>Contexto (o problema que levou à decisão)<textarea name="context" maxlength="5000"></textarea></label>
        <label>Justificativa<textarea name="description" required minlength="10" maxlength="5000"></textarea></label>
        <div class="row">
          <div><label>Status<select name="status">
            <option value="ACCEPTED">Aceita</option><option value="PROPOSED">Proposta</option>
            <option value="DEPRECATED">Obsoleta</option><option value="REJECTED">Rejeitada</option></select></label></div>
          <div><label>Responsável<input name="author" required maxlength="120" value="${esc((session.user || {}).name || "")}"></label></div>
          <div><label>Data<input name="decisionDate" type="date" max="${today}" value="${today}"></label></div>
        </div>
        <label>Eventos relacionados (até 50)</label>
        <div class="checklist">${options || '<p class="meta">Sincronize um repositório para listar eventos.</p>'}</div>
        <p><button type="submit">Registrar decisão</button></p>
      </form>`;
    onSubmit("decision-form", async (data) => {
      const body = {
        title: data.get("title"), context: data.get("context") || null, description: data.get("description"),
        status: data.get("status"), author: data.get("author"), decisionDate: data.get("decisionDate") || null,
        eventIds: data.getAll("eventIds"),
      };
      const decision = await api(`/projects/${project.id}/decisions`, { method: "POST", body });
      toast("Decisão registrada.", true);
      location.hash = `#/p/${project.id}/decision/${decision.id}`;
    });
  }

  // ---------------------------------------------------------------- C3 — linha do tempo
  async function timelineTab(el, project) {
    async function run(page) {
      const result = await api(`/projects/${project.id}/timeline` + qs({ page, size: 20 }));
      el.innerHTML = result.items.length ? `
        <ul class="timeline">${result.items.map((h) => `
          <li><strong>${esc(ACTION_LABEL[h.action] || h.action)}</strong>
            <div>${esc(h.description)}</div>
            <div class="meta">${fmtDate(h.createdAt)}</div></li>`).join("")}
        </ul>${pager(result.page, result.totalPages, (p) => run(p).catch((e) => toast(e.message)))}`
        : '<p class="empty">Nada registrado ainda.</p>';
    }
    await run(0);
  }

  // ---------------------------------------------------------------- C4, A5, A6 — eventos e repositórios
  async function eventsTab(el, project, params) {
    const repos = project.repositories.map((r) => `
      <tr><td>${esc(r.fullName)}</td><td>${fmtDate(r.lastSyncedAt)}</td>
      <td><button class="secondary" data-sync="${r.id}">Sincronizar agora</button></td></tr>`).join("");
    el.innerHTML = `
      <h2>Repositórios</h2>
      <div class="table-wrap"><table>
        <thead><tr><th>Repositório</th><th>Última sincronização</th><th></th></tr></thead>
        <tbody>${repos || '<tr><td colspan="3" class="meta">Nenhum repositório vinculado.</td></tr>'}</tbody>
      </table></div>
      <form id="repo-form" class="card" style="margin-top:12px"><div class="row">
        <div><label>Dono<input name="owner" required placeholder="joapedu"></label></div>
        <div><label>Repositório público<input name="name" required placeholder="sentinel"></label></div>
        <div class="shrink"><button type="submit">Vincular</button></div>
      </div></form>
      <h2>Eventos</h2>
      <form id="filter-form" class="card"><div class="row">
        <div><label>Repositório<select name="repo"><option value="">todos</option>
          ${project.repositories.map((r) => `<option value="${r.id}">${esc(r.fullName)}</option>`).join("")}</select></label></div>
        <div><label>Tipo<select name="type"><option value="">todos</option>
          <option value="ISSUE">Issue</option><option value="PULL_REQUEST">Pull request</option><option value="COMMIT">Commit</option></select></label></div>
        <div><label>Estado<select name="state"><option value="">todos</option>
          <option value="ABERTO">Aberto</option><option value="FECHADO">Fechado</option><option value="MESCLADO">Mesclado</option></select></label></div>
        <div><label>Texto<input name="q" placeholder="título, autor, número"></label></div>
        <div class="shrink"><button type="submit">Filtrar</button></div>
      </div></form>
      <div id="event-list"></div>`;

    el.querySelectorAll("[data-sync]").forEach((button) => button.addEventListener("click", async () => {
      button.disabled = true;
      try {
        const r = await api(`/projects/${project.id}/repositories/${button.dataset.sync}/sync`, { method: "POST" });
        toast(`Sincronizado: ${r.created} novo(s), ${r.updated} atualizado(s).`, true);
        route();
      } catch (e) { toast(e.message); button.disabled = false; }
    }));

    onSubmit("repo-form", async (data) => {
      await api(`/projects/${project.id}/repositories`, { method: "POST", body: { owner: data.get("owner").trim(), name: data.get("name").trim() } });
      toast("Repositório vinculado. Clique em Sincronizar agora.", true);
      route();
    });

    async function run(filters, page) {
      const path = filters.repo
        ? `/projects/${project.id}/repositories/${filters.repo}/events`
        : `/projects/${project.id}/events`;
      const result = await api(path + qs({ type: filters.type, state: filters.state, q: filters.q, page, size: 20 }));
      document.getElementById("event-list").innerHTML = result.items.length ? `
        <div class="table-wrap"><table>
          <thead><tr><th>Tipo</th><th>Nº/SHA</th><th>Título</th><th>Autor</th><th>Estado</th><th>Data</th></tr></thead>
          <tbody>${result.items.map((e) => `<tr>
            <td>${badge(e.type)}</td>
            <td>${e.url ? `<a href="${esc(e.url)}" target="_blank" rel="noopener">${esc(e.externalId.slice(0, 10))}</a>` : esc(e.externalId)}</td>
            <td>${esc(e.title)}</td><td>${esc(e.author || "")}</td><td>${esc(e.state || "—")}</td><td>${fmtDate(e.occurredAt)}</td>
          </tr>`).join("")}</tbody></table></div>
        <p class="meta">${result.totalElements} evento(s)</p>
        ${pager(result.page, result.totalPages, (p) => run(filters, p).catch((e) => toast(e.message)))}`
        : '<p class="empty">Nenhum evento. Vincule um repositório e sincronize.</p>';
    }

    onSubmit("filter-form", async (data) => {
      await run({ repo: data.get("repo"), type: data.get("type"), state: data.get("state"), q: data.get("q") }, 0);
    });
    await run(params, 0);
  }

  // ---------------------------------------------------------------- C5 — pendências
  async function pendingTab(el, project, params) {
    const days = Number(params.days || 30);
    const items = await api(`/projects/${project.id}/pending-events` + qs({ days }));
    el.innerHTML = `
      <form id="days-form" class="card"><div class="row">
        <div><label>Últimos N dias<input name="days" type="number" min="1" max="365" value="${days}"></label></div>
        <div class="shrink"><button type="submit">Atualizar</button></div>
      </div></form>
      <p class="subtitle">Pull requests mesclados sem nenhuma decisão ligada: mudanças que entraram no código sem o motivo registrado.</p>
      ${items.length ? items.map((p) => `
        <div class="card">
          ${badge("PULL_REQUEST")} <strong>#${esc(p.number)}</strong> ${esc(p.title)}
          <p class="meta">${esc(p.repository)} · ${esc(p.author || "")} · ${fmtDate(p.occurredAt)}
          ${p.url ? ` · <a href="${esc(p.url)}" target="_blank" rel="noopener">abrir no GitHub</a>` : ""}</p>
        </div>`).join("") : '<p class="empty">Nenhuma pendência no período. 🎉</p>'}`;
    onSubmit("days-form", async (data) => { location.hash = `#/p/${project.id}/pending?days=${data.get("days")}`; });
  }

  // ---------------------------------------------------------------- roteador
  async function route() {
    updateHeader();
    const [path, query] = (location.hash.slice(1) || "/projects").split("?");
    const params = Object.fromEntries(new URLSearchParams(query || ""));
    const parts = path.split("/").filter(Boolean);
    if (!session.token && parts[0] !== "login") { location.hash = "#/login"; return; }
    try {
      if (parts[0] === "login") return loginView();
      if (parts[0] === "projects" || parts.length === 0) return await projectsView();
      if (parts[0] === "p" && parts[1]) {
        const projectId = parts[1];
        const tab = parts[2] || "search";
        if (tab === "decision" && parts[3]) {
          return await projectFrame(projectId, "", (el, project) => decisionTab(el, project, parts[3]));
        }
        const tabs = {
          search: (el, project) => searchTab(el, project, params),
          new: (el, project) => newDecisionTab(el, project),
          timeline: (el, project) => timelineTab(el, project),
          events: (el, project) => eventsTab(el, project, params),
          pending: (el, project) => pendingTab(el, project, params),
        };
        return await projectFrame(projectId, tab, tabs[tab] || tabs.search);
      }
      location.hash = "#/projects";
    } catch (error) {
      toast(error.message);
    }
  }

  window.addEventListener("hashchange", route);
  route();
})();
