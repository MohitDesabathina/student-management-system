@import java.util.List
@import sms.service.ImportService
@import sms.web.Chrome

@param Chrome page
@param List<ImportService.RowError> errors

@template.layout(page = page, title = "Import students", content = @`
    <p><a href="/sections">Back to sections</a></p>
    <h1>Import students</h1>

    <section class="card">
        <p>UTF-8 CSV with the header <code>student_number,full_name,email</code>. At most 1 MB and 5,000 rows.</p>
        <form method="post" action="/admin/import" enctype="multipart/form-data" class="stacked">
            <input type="hidden" name="csrf" value="${page.csrf()}">
            <label>File <input type="file" name="file" accept=".csv,text/csv" required></label>
            <button type="submit">Import</button>
        </form>
    </section>
    @if(!errors.isEmpty())
        <p class="alert" role="alert">Nothing was imported. Fix these and upload the file again.</p>
        <div class="scroll">
            <table>
                <thead><tr><th>Line</th><th>Column</th><th>Problem</th></tr></thead>
                <tbody>
                @for(var error : errors)
                    <tr><td>${error.line()}</td><td>${error.column()}</td><td>${error.reason()}</td></tr>
                @endfor
                </tbody>
            </table>
        </div>
    @endif
`)
