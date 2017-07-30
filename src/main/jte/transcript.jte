@import sms.service.TranscriptService
@import sms.web.Chrome

@param Chrome page
@param TranscriptService.Transcript transcript

@template.layout(page = page, title = "Transcript " + transcript.studentNumber(), content = @`
    <p class="screen-only"><a href="/sections">Back to sections</a></p>
    <h1>Transcript: ${transcript.fullName()} (${transcript.studentNumber()})</h1>
    <p class="summary">Cumulative GPA: <strong>${transcript.cumulativeGpa()}</strong></p>
    @if(transcript.terms().isEmpty())
        <p class="muted">No courses yet.</p>
    @endif
    @for(var term : transcript.terms())
        <h2>${term.code()}</h2>
        <div class="scroll">
            <table>
                <thead><tr><th>Section</th><th>Title</th><th>Credits</th><th>Grade</th></tr></thead>
                <tbody>
                @for(var line : term.lines())
                    <tr>
                        <td>${line.sectionCode()}</td>
                        <td>${line.title()}</td>
                        <td>${line.credits()}</td>
                        <td>
                            @if(line.grade() == null)
                                In progress
                            @else
                                ${line.grade()}
                            @endif
                        </td>
                    </tr>
                @endfor
                </tbody>
            </table>
        </div>
        <p>Term GPA: ${term.gpa()}</p>
    @endfor
`)
