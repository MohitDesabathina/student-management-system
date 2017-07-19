@import gg.jte.Content
@import sms.web.Chrome

@param Chrome page
@param String title
@param Content content

<!DOCTYPE html>
<html lang="en">
<head>
    <meta charset="utf-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title>${title}</title>
    <link rel="stylesheet" href="/style.css">
</head>
<body>
<header class="bar screen-only">
    <span class="brand">Student records</span>
    @if(page.actor() != null)
        <nav aria-label="Main">
            <a href="/sections">Sections</a>
            @if(page.isStudent())
                <a href="/students/${page.actor().studentId()}/transcript">My transcript</a>
            @endif
            @if(page.isAdmin())
                <a href="/admin/students">Find a student</a>
                <a href="/admin/import">Import students</a>
                <a href="/admin/audit">Audit log</a>
            @endif
        </nav>
        <span class="muted">Signed in as <strong>${page.username()}</strong></span>
        <form method="post" action="/logout">
            <input type="hidden" name="csrf" value="${page.csrf()}">
            <button type="submit" class="quiet">Sign out</button>
        </form>
    @endif
</header>
<main>
    @if(page.message() != null)
        <p class="flash" role="status">${page.message()}</p>
    @endif
    ${content}
</main>
</body>
</html>
