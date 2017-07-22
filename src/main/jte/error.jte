@import sms.web.Chrome

@param Chrome page
@param String heading
@param String code
@param String message
@param String back

@template.layout(page = page, title = heading, content = @`
    <section class="card">
        <h1>${heading}</h1>
        <p class="alert" role="alert">${message}</p>
        <p class="actions">
            @if(!back.isEmpty())
                <a href="${back}">Back to the roster</a>
            @endif
            @if(page.actor() != null)
                <a href="/sections">Back to sections</a>
            @else
                <a href="/login">Sign in</a>
            @endif
        </p>
        <p class="muted">Code ${code}</p>
    </section>
`)
