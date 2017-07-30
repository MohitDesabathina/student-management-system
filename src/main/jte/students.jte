@import sms.repo.StudentRepo
@import sms.web.Chrome

@param Chrome page
@param String query
@param StudentRepo.Listed student
@param String problem

@template.layout(page = page, title = "Find a student", content = @`
    <h1>Find a student</h1>
    <section class="card narrow">
        <form method="get" action="/admin/students" class="stacked" role="search">
            <label>Student number <input name="number" value="${query}" maxlength="20" autocapitalize="none" required></label>
            <button type="submit">Find</button>
        </form>
    </section>
    @if(problem != null)
        <p class="alert" role="alert">${problem}</p>
    @endif
    @if(student != null)
        <section class="card">
            <h2>${student.fullName()}</h2>
            <p>Student number ${student.number()}</p>
            <p class="actions"><a href="/students/${student.id()}/transcript">Open transcript</a></p>
        </section>
    @endif
`)
