const $ = (id) => document.getElementById(id);
const when = (time) => new Date(time).toLocaleString();

// Text only, everywhere: what people wrote must never become markup.
function make(tag, text, props = {}) {
  const element = Object.assign(document.createElement(tag), props);
  if (text !== undefined) element.textContent = text;
  return element;
}

async function call(path, options) {
  const response = await fetch(`/ops/api/reports${path}`, options);
  if (!response.ok) throw new Error(`The server answered ${response.status}.`);
  return response.status === 204 ? undefined : response.json();
}

async function attempt(action) {
  try {
    await action();
  } catch (error) {
    $("status").textContent = `${error.message} Reload the page to try again.`;
  }
}

async function showList() {
  const reports = await call("");
  $("status").textContent = reports.length ? `${reports.length} waiting, oldest first.` : "Nothing is waiting.";
  const table = make("table");
  const head = table.createTHead().insertRow();
  for (const title of ["Received", "Reason", "People reporting them", "Messages", ""]) {
    head.append(make("th", title, { scope: "col" }));
  }
  const body = table.createTBody();
  for (const report of reports) {
    const row = body.insertRow();
    row.append(
      make("td", when(report.createdAt)),
      make("td", report.category.toLowerCase()),
      make("td", String(report.openReporters)),
      make("td", report.hasText ? "yes" : "no"),
    );
    const cell = make("td");
    cell.append(make("button", "Open", { onclick: () => attempt(() => showReport(report.id)) }));
    row.append(cell);
  }
  $("list").replaceChildren(...(reports.length ? [table] : []));
}

async function showReport(id) {
  const report = await call(`/${id}`);
  const list = make("ol");
  for (const line of report.lines) {
    const who = line.fromReported ? `${report.reportedName} (reported)` : report.reporterName;
    list.append(
      make("li", `${who}, ${when(line.at)}: ${line.text}`, {
        className: line.fromReported ? "reported" : "",
      }),
    );
  }
  const decide = (label, decision) =>
    make("button", label, {
      onclick: () =>
        attempt(async () => {
          await call(`/${id}/decision`, {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ decision }),
          });
          $("report").hidden = true;
          await showList();
        }),
    });
  $("report").replaceChildren(
    make("h2", `${report.reportedName}, reported for ${report.category.toLowerCase()}`),
    make("p", `Received ${when(report.createdAt)}. Reported by ${report.openReporters} people in the last day.`),
    make("p", report.suspendedUntil ? `Paused until ${when(report.suspendedUntil)}.` : "Not paused."),
    make("p", report.note ? `Reporter's note: ${report.note}` : "No note."),
    report.lines.length ? list : make("p", "The messages were no longer available."),
    decide("Dismiss", "DISMISS"),
    decide("Pause for a day", "SUSPEND_DAY"),
    decide("Stop this browser from chatting", "SUSPEND_SESSION"),
  );
  $("report").hidden = false;
  $("report").scrollIntoView();
}

attempt(showList);
