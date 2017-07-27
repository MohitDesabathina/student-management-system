@import sms.domain.Grade
@import sms.service.RosterService
@import sms.web.Chrome

@param Chrome page
@param RosterService.Roster roster

@template.layout(page = page, title = "Roster " + roster.section().code() + ", " + roster.section().termCode(), content = @`
    <p><a href="/sections">Back to sections</a></p>
    <h1>${roster.section().code()} ${roster.section().title()}, ${roster.section().termCode()}</h1>
    <p class="muted">Instructor: ${roster.section().instructor()}</p>
    @if(roster.members().isEmpty())
        <p class="muted">Nobody is enrolled in this section.</p>
    @else
        <table class="stack">
            <thead><tr><th>Student</th><th>Name</th><th>Grade</th><th>Action</th></tr></thead>
            <tbody>
            @for(var member : roster.members())
                <tr>
                    <td>${member.studentNumber()}</td>
                    <td data-label="Name">
                        <span>${member.fullName()}</span>
                        @if(page.isAdmin())
                            <a class="aside" href="/students/${member.studentId()}/transcript">Transcript</a>
                        @endif
                    </td>
                    <td data-label="Grade">
                        @if(member.grade() != null)
                            ${member.grade()}
                        @else
                            <span class="muted">Not graded</span>
                        @endif
                    </td>
                    <td data-label="${page.isInstructor() || roster.section().open() && member.grade() == null ? "Action" : null}">
                        @if(page.isInstructor())
                            <form method="post" action="/enrolments/${member.enrolmentId()}/grade" class="inline">
                                <input type="hidden" name="csrf" value="${page.csrf()}">
                                <input type="hidden" name="sectionId" value="${roster.section().id()}">
                                <input type="hidden" name="expectedGrade" value="${member.grade() == null ? "" : member.grade()}">
                                <select name="grade" aria-label="Grade for ${member.fullName()} in ${roster.section().code()}" required>
                                    <option value="">choose</option>
                                    @for(var grade : Grade.values())
                                        <option value="${grade.letter()}" selected="${grade.letter().equals(member.grade())}">${grade.letter()}</option>
                                    @endfor
                                </select>
                                <button type="submit" aria-label="Save grade for ${member.fullName()} in ${roster.section().code()}">Save</button>
                            </form>
                        @endif
                        @if(page.isAdmin() && roster.section().open() && member.grade() == null)
                            <form method="post" action="/enrolments/${member.enrolmentId()}/drop" class="inline"><input type="hidden" name="csrf" value="${page.csrf()}"><button type="submit" class="quiet" aria-label="Drop ${member.studentNumber()} from ${roster.section().code()}">Drop</button></form>
                        @endif
                    </td>
                </tr>
            @endfor
            </tbody>
        </table>
    @endif
`)
