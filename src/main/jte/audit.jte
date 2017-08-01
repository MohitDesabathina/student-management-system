@import sms.service.AuditService
@import sms.web.Chrome

@param Chrome page
@param AuditService.Page log

@template.layout(page = page, title = "Audit log", content = @`
    <p><a href="/sections">Back to sections</a></p>
    <h1>Audit log, page ${log.number()}</h1>
    <div class="scroll">
        <table>
            <thead><tr><th>Time (UTC)</th><th>User</th><th>Action</th><th>Target</th><th>Outcome</th><th>Detail</th></tr></thead>
            <tbody>
            @for(var entry : log.entries())
                <tr>
                    <td>${entry.atUtc().toString()}</td>
                    <td>
                        @if(entry.username() != null)
                            ${entry.username()}
                        @endif
                    </td>
                    <td>${entry.action()}</td>
                    <td>
                        ${entry.entity()}
                        @if(entry.entityId() != null)
                            ${entry.entityId()}
                        @endif
                    </td>
                    <td>${entry.outcome()}</td>
                    <td>${entry.detail()}</td>
                </tr>
            @endfor
            </tbody>
        </table>
    </div>
    <p class="actions">
        @if(log.number() > 1)
            <a href="/admin/audit?page=${log.number() - 1}">Newer</a>
        @endif
        @if(log.hasNext())
            <a href="/admin/audit?page=${log.number() + 1}">Older</a>
        @endif
    </p>
`)
