@import sms.web.Chrome

@param Chrome page
@param String error

@template.layout(page = page, title = "Sign in", content = @`
    <section class="card narrow">
        <h1>Sign in</h1>
        @if(!error.isEmpty())
            <p class="alert" role="alert">${error}</p>
        @endif
        <form method="post" action="/login" class="stacked">
            <input type="hidden" name="csrf" value="${page.csrf()}">
            <label>Username <input name="username" autocomplete="username" autocapitalize="none" required></label>
            <label>Password <input name="password" type="password" autocomplete="current-password" required></label>
            <button type="submit">Sign in</button>
        </form>
    </section>
`)
