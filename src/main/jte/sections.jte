@import java.util.List
@import java.util.Map
@import sms.domain.Grade
@import sms.domain.Prerequisites
@import sms.repo.SectionRepo
@import sms.web.Chrome

@param Chrome page
@param sms.service.SectionSearch search
@param List<SectionRepo.Listed> sections
@param Map<Long, List<Prerequisites.Requirement>> prerequisites

@template.layout(page = page, title = "Sections", content = @`
    <h1>Sections</h1>
    <form class="catalogue" action="/sections" method="get" role="search">
        <label>Course, term or instructor
            <input type="search" name="q" maxlength="80" value="${search.query()}" placeholder="Search by code, title or name">
        </label>
        <label>Show
            <select name="view">
                <option value="all" selected="${search.view().equals("all")}">All sections</option>
                <option value="open" selected="${search.view().equals("open")}">Seats available</option>
                <option value="full" selected="${search.view().equals("full")}">Full sections</option>
                <option value="closed" selected="${search.view().equals("closed")}">Closed terms</option>
                @if(!page.isAdmin())
                    <option value="mine" selected="${search.view().equals("mine")}">${page.isStudent() ? "My enrolments" : "My teaching"}</option>
                @endif
            </select>
        </label>
        <button type="submit">Find sections</button>
        <a href="/sections">Reset</a>
    </form>
    <div class="availability" aria-label="Summary across all sections matching the search text">
        <div><strong>${search.remaining()}</strong> seats available</div>
        <div><strong>${search.available()}</strong> sections with seats</div>
        <div><strong>${search.full()}</strong> full in open terms</div>
    </div>
    <p role="status">Showing ${sections.size()} of ${search.total()} search matches.
        @if(search.view().equals("open"))
            Fewest seats first. Prerequisites still apply.
        @endif
    </p>
    @if(sections.isEmpty())
        <p class="card">No matching sections. Try fewer keywords or <a href="/sections">clear all filters</a>.</p>
    @else
    <table class="stack">
        <thead><tr><th>Section</th><th>Term</th><th>Instructor</th><th>Seats left</th><th>Action</th></tr></thead>
        <tbody>
        @for(var section : sections)
            <tr>
                <td>
                    <strong>${section.code()}</strong> ${section.title()}
                    @if(page.isAdmin() || page.isInstructor() && section.instructorId() == page.actor().userId())
                        <a class="aside" href="/sections/${section.id()}/roster" aria-label="Roster of ${section.label()}">Roster</a>
                    @endif
                    @if(prerequisites.containsKey(section.courseId()))
                        <span class="needs">Requires @for(var required : prerequisites.get(section.courseId()))@if(!required.equals(prerequisites.get(section.courseId()).getFirst())), @endif${required.code()} (${Grade.lowestWorth(required.minPoints()).letter()} or better)@endfor</span>
                    @endif
                </td>
                <td data-label="Term">${section.termCode()}</td>
                <td data-label="Instructor">${section.instructor()}</td>
                <td data-label="Seats left">
                    <span>${section.seatsLeft()} of ${section.capacity()}</span>
                    @if(section.open() && section.seatsLeft() == 1)
                        <span class="last-seat">Last seat</span>
                    @endif
                    @if(page.isAdmin())
                        <form method="post" action="/sections/${section.id()}/capacity" class="inline">
                            <input type="hidden" name="csrf" value="${page.csrf()}">
                            <input name="capacity" type="number" class="short" min="0" max="1000" value="${section.capacity()}" aria-label="Capacity of ${section.label()}" required>
                            <button type="submit" class="quiet" aria-label="Set capacity of ${section.label()}">Set capacity</button>
                        </form>
                    @endif
                </td>
                <td data-label="Action">
                    @if(page.isStudent() && section.enrolled())
                        <span class="tag">Enrolled</span>
                        @if(section.grade() != null)
                            <span>(grade ${section.grade()})</span>
                        @elseif(section.open())
                            <form method="post" action="/enrolments/${section.enrolmentId()}/drop" class="inline"><input type="hidden" name="csrf" value="${page.csrf()}"><button type="submit" class="quiet" aria-label="Drop ${section.label()}">Drop</button></form>
                        @endif
                    @elseif(page.isStudent() && section.open() && section.seatsLeft() <= 0)
                        <span class="muted">Full</span>
                    @elseif(page.isStudent() && section.open())
                        <form method="post" action="/sections/${section.id()}/enrol" class="inline"><input type="hidden" name="csrf" value="${page.csrf()}"><button type="submit" aria-label="Enrol in ${section.label()}">Enrol</button></form>
                    @elseif(page.isAdmin() && section.open())
                        <form method="post" action="/sections/${section.id()}/enrol" class="inline">
                            <input type="hidden" name="csrf" value="${page.csrf()}">
                            <input name="studentNumber" class="medium" maxlength="20" placeholder="Student number" autocapitalize="none" aria-label="Student number to enrol in ${section.label()}" required>
                            <button type="submit" aria-label="Enrol in ${section.label()}">Enrol</button>
                        </form>
                    @elseif(!section.open())
                        <span class="muted">Closed</span>
                    @endif
                </td>
            </tr>
        @endfor
        </tbody>
    </table>
    @endif
`)
