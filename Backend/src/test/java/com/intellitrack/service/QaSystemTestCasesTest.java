package com.intellitrack.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.intellitrack.entity.*;
import com.intellitrack.repository.*;
import com.intellitrack.security.JwtTokenProvider;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;
import java.util.stream.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** The "IntelliTrack System Test Cases" document, run through the HTTP API with one throwaway database. */
@SpringBootTest(properties={
    "spring.datasource.url=jdbc:h2:mem:qa;DB_CLOSE_DELAY=-1","spring.datasource.driver-class-name=org.h2.Driver",
    "spring.datasource.username=sa","spring.datasource.password=","spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
    "spring.jpa.hibernate.ddl-auto=create-drop","spring.sql.init.mode=never","jwt.secret=test-only-signing-secret-at-least-thirty-two-characters",
    "spring.security.oauth2.client.registration.google.client-id=test-client","spring.security.oauth2.client.registration.google.client-secret=test-secret",
    "ai.api.key=","google.cloud.service-account-json=","google.token-encryption-key=","spring.mail.test-connection=false"
})
@ActiveProfiles("test") @AutoConfigureMockMvc @Transactional
class QaSystemTestCasesTest {
    static final String TERM="2026-2027 / 1", PASSWORD="QaPassword@2026!";
    static final ZoneId MANILA=ZoneId.of("Asia/Manila");
    @Autowired MockMvc mvc; @Autowired JwtTokenProvider jwt; @Autowired ObjectMapper json;
    @Autowired UserRepository users; @Autowired SubjectRepository subjects; @Autowired ClassSectionRepository sections;
    @Autowired StudentEnrollmentRepository enrollments; @Autowired ProjectGroupRepository groups;
    User student,classmate,outsider,adviser,otherAdviser,coordinator,admin;
    Subject subject; ProjectGroup group; StudentEnrollment studentEnrollment,outsiderEnrollment;

    @BeforeEach void setup(){
        String hash=new BCryptPasswordEncoder().encode(PASSWORD);
        student=users.save(new User("Sam","Student","qa-student@test.invalid",hash,"student"));
        classmate=users.save(new User("Cara","Classmate","qa-classmate@test.invalid",hash,"student"));
        outsider=users.save(new User("Otto","Outsider","qa-outsider@test.invalid",hash,"student"));
        adviser=users.save(new User("Ada","Adviser","qa-adviser@test.invalid",hash,"adviser"));
        otherAdviser=users.save(new User("Otis","Adviser","qa-other-adviser@test.invalid",hash,"adviser"));
        coordinator=users.save(new User("Cora","Coordinator","qa-coordinator@test.invalid",hash,"coordinator"));
        admin=users.save(new User("Al","Admin","qa-admin@test.invalid",hash,"administrator"));
        subject=new Subject();subject.setCode("IT411");subject.setName("Capstone and Research 2");subjects.save(subject);
        var section=new ClassSection();section.setSubject(subject);section.setSection("G1");section.setAcademicTerm(TERM);sections.save(section);
        group=new ProjectGroup();group.setTitle("Team QA");group.setCode("GRP-QA");group.setSubject(subject);group.setAcademicTerm(TERM);group.setAdviser(adviser);
        studentEnrollment=enroll(student,section,"21-0000-001");
        group.getStudents().add(studentEnrollment);group.getStudents().add(enroll(classmate,section,"21-0000-002"));groups.saveAndFlush(group);
        outsiderEnrollment=enroll(outsider,section,"21-0000-003");
    }
    StudentEnrollment enroll(User u,ClassSection section,String id){
        var e=new StudentEnrollment();e.setStudent(u);e.setClassSection(section);e.setStudentId(id);e.setFullName(u.getFirstName()+" "+u.getLastName());
        e.setEmail(u.getEmail());e.setProgression(StudentEnrollment.Progression.ELIGIBLE);return enrollments.save(e);
    }
    String bearer(User u){return "Bearer "+jwt.generateToken(u);}
    LocalDateTime manila(){return LocalDateTime.now(MANILA).withNano(0);}
    String login(String email,String password,String audience){return "{\"email\":\""+email+"\",\"password\":\""+password+"\",\"audience\":\""+audience+"\"}";}
    JsonNode getJson(String path,User as)throws Exception{return json.readTree(mvc.perform(get(path).header("Authorization",bearer(as))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));}
    long requirement(Long id,String name,LocalDateTime due,String reason)throws Exception{
        var body=new LinkedHashMap<String,Object>();body.put("id",id);body.put("subjectId",subject.getId());body.put("term",TERM);body.put("name",name);body.put("dueAt",due.toString());body.put("reason",reason);body.put("active",true);
        var result=mvc.perform(post("/api/academic/requirements").header("Authorization",bearer(coordinator)).contentType("application/json").content(json.writeValueAsString(body))).andExpect(status().isOk()).andReturn();
        return json.readTree(result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8)).get("id").asLong();
    }
    long submit(User as,long requirementId,String link)throws Exception{
        var body=Map.of("googleDocUrl",link,"groupId",group.getId(),"deliverableId",requirementId,"notes","QA");
        var result=mvc.perform(post("/api/tracking/submit").header("Authorization",bearer(as)).contentType("application/json").content(json.writeValueAsString(body))).andExpect(status().isOk()).andReturn();
        return json.readTree(result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8)).get("id").asLong();
    }
    JsonNode row(User as,long requirementId)throws Exception{
        // Used with student accounts, which only receive their own rows.
        for(var r:getJson("/api/tracking",as).get("rows"))if(r.get("deliverableId").asLong()==requirementId)return r;
        return fail("No tracking row for requirement "+requirementId);
    }
    List<String> notices(User u)throws Exception{
        var out=new ArrayList<String>();for(var n:getJson("/api/notifications/"+u.getId(),u))out.add(n.get("message").asText());return out;
    }

    // 3.1.1 Authentication
    @Test void AUTH_001_validStaffLoginReturnsRoleForDashboardRedirect()throws Exception{
        for(var u:List.of(adviser,coordinator,admin))
            mvc.perform(post("/api/auth/login").contentType("application/json").content(login(u.getEmail(),PASSWORD,"staff")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.token").isNotEmpty()).andExpect(jsonPath("$.role").value(u.getRole()));
    }
    @Test void AUTH_002_invalidCredentialsAreDenied()throws Exception{
        mvc.perform(post("/api/auth/login").contentType("application/json").content(login(coordinator.getEmail(),"WrongPassword1!","staff"))).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/login").contentType("application/json").content(login("nobody@test.invalid",PASSWORD,"staff"))).andExpect(status().isUnauthorized());
        // Students may only use Google sign-in; a password is never accepted for them.
        mvc.perform(post("/api/auth/login").contentType("application/json").content(login(student.getEmail(),PASSWORD,"student"))).andExpect(jsonPath("$.token").doesNotExist());
    }
    @Test void AUTH_003_blankCredentialsAreRejectedWithoutServerError()throws Exception{
        mvc.perform(post("/api/auth/login").contentType("application/json").content(login("","","staff"))).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/login").contentType("application/json").content("{\"audience\":\"staff\"}")).andExpect(status().isUnauthorized());
    }

    // 3.1.2 Role-based access control
    @Test void RBAC_001_and_004_studentIsBlockedFromStaffModules()throws Exception{
        mvc.perform(get("/api/tracking").header("Authorization",bearer(student))).andExpect(status().isOk());
        for(String path:List.of("/api/academic","/api/groups","/api/users","/api/admin/overview","/api/system-config","/api/tracking/import/history","/api/audit"))
            mvc.perform(get(path).header("Authorization",bearer(student))).andExpect(status().isForbidden());
    }
    @Test void RBAC_002_adviserReachesAdviserModulesButNotCoordinatorFunctions()throws Exception{
        mvc.perform(get("/api/tracking").header("Authorization",bearer(adviser))).andExpect(status().isOk());
        mvc.perform(get("/api/notifications/"+adviser.getId()).header("Authorization",bearer(adviser))).andExpect(status().isOk());
        for(String path:List.of("/api/academic","/api/groups","/api/users","/api/tracking/import/history","/api/admin/overview"))
            mvc.perform(get(path).header("Authorization",bearer(adviser))).andExpect(status().isForbidden());
        mvc.perform(post("/api/academic/requirements").header("Authorization",bearer(adviser)).contentType("application/json").content("{}")).andExpect(status().isForbidden());
    }
    @Test void RBAC_003_coordinatorManagesAcademicsAndAdminHasFullAccess()throws Exception{
        for(String path:List.of("/api/tracking","/api/academic","/api/groups","/api/subjects","/api/users","/api/audit"))
            mvc.perform(get(path).header("Authorization",bearer(coordinator))).andExpect(status().isOk());
        mvc.perform(get("/api/admin/overview").header("Authorization",bearer(coordinator))).andExpect(status().isForbidden());
        for(String path:List.of("/api/tracking","/api/academic","/api/groups","/api/users","/api/admin/overview","/api/system-config"))
            mvc.perform(get(path).header("Authorization",bearer(admin))).andExpect(status().isOk());
    }

    // 3.1.4 Home dashboard + 3.2.1 Deadline monitoring + 3.3.2 Notifications
    @Test void DMCT_001_004_and_NA_requirementsAppearUpdateAndNotifyStudents()throws Exception{
        var due=manila().plusDays(3).withHour(23).withMinute(59).withSecond(0);
        long id=requirement(null,"QA Proposal",due,null);
        var r=row(student,id);
        assertEquals("AWAITING_SUBMISSION",r.get("status").asText(),"SSM-002 pending status");
        assertEquals(due,LocalDateTime.parse(r.get("dueAt").asText()),"DMCT-001 due date shown");
        // DMCT-004: deadline change requires a reason and is reflected immediately.
        mvc.perform(post("/api/academic/requirements").header("Authorization",bearer(coordinator)).contentType("application/json")
            .content(json.writeValueAsString(Map.of("id",id,"subjectId",subject.getId(),"term",TERM,"name","QA Proposal","dueAt",due.plusDays(2).toString(),"active",true)))).andExpect(status().isBadRequest());
        requirement(id,"QA Proposal",due.plusDays(2),"Extension for QA");
        assertEquals(due.plusDays(2),LocalDateTime.parse(row(student,id).get("dueAt").asText()),"DMCT-004 updated deadline");
        // NA-001 / NA-002 / HDN-003: the student is told about the new and the changed deadline, in readable text.
        var studentNotices=notices(student);
        assertTrue(studentNotices.stream().anyMatch(m->m.startsWith("New requirement: QA Proposal")),studentNotices::toString);
        assertTrue(studentNotices.stream().anyMatch(m->m.startsWith("Requirement updated: QA Proposal")),studentNotices::toString);
        studentNotices.forEach(m->assertFalse(m.contains(" ? "),"Garbled separator in notification: "+m));
        // Students from another subject/term are not notified; the adviser is not spammed with student deadline notices.
        assertTrue(notices(adviser).stream().noneMatch(m->m.contains("QA Proposal")));
    }
    @Test void DMCT_002_NA_001_reminderWindowsMatchTheDeadline(){
        var now=manila();
        assertNull(DeadlineAutomationService.reminder(now.plusDays(3),now));
        assertEquals("Due within 24 hours",DeadlineAutomationService.reminder(now.plusHours(5),now));
        assertEquals("Due within one hour",DeadlineAutomationService.reminder(now.plusMinutes(30),now));
        assertEquals("Overdue",DeadlineAutomationService.reminder(now.minusMinutes(1),now));
    }
    @Test void DMCT_003_SSM_003_overdueAndLateStatuses()throws Exception{
        long past=requirement(null,"QA Late Report",manila().minusDays(1),null);
        assertEquals("OVERDUE",row(student,past).get("status").asText(),"DMCT-003 overdue before submitting");
        submit(student,past,"https://github.com/qa/late-report");
        assertEquals("SUBMITTED_LATE",row(student,past).get("status").asText(),"SSM-003 late submission");
        var endOfToday=manila().withHour(23).withMinute(59).withSecond(0);
        Assumptions.assumeTrue(manila().isBefore(endOfToday),"Skipped in the last minute of the day");
        long today=requirement(null,"QA Due Today",endOfToday,null);
        assertEquals("DUE_TODAY",row(student,today).get("status").asText());
    }

    // 3.2.2 Submission status + 3.2.3 File version tracking + adviser review + 3.3.1 analytics
    @Test void SSM_001_FVT_001_004_RSA_001_004_submissionLifecycle()throws Exception{
        long id=requirement(null,"QA Chapter 1",manila().plusDays(5),null);
        var before=getJson("/api/tracking",coordinator).get("summary");
        long submission=submit(student,id,"https://capstone-qa.example.org/chapter-1-draft");
        assertEquals("SUBMITTED_ON_TIME",row(student,id).get("status").asText(),"SSM-001 submitted status");
        // FVT-001 / FVT-003: a replacement becomes version 2 and version 1 is kept.
        assertEquals(submission,submit(student,id,"https://github.com/qa/chapter-1"));
        var history=getJson("/api/tracking/"+submission+"/history",student);
        assertEquals(List.of(2,1),StreamSupport.stream(history.spliterator(),false).map(v->v.get("version").asInt()).toList(),"FVT-002 version labels");
        assertEquals("https://capstone-qa.example.org/chapter-1-draft",history.get(1).get("googleDocUrl").asText(),"FVT-003 previous version preserved");
        assertTrue(history.get(0).hasNonNull("submittedAt"),"FVT-002 timestamps");
        // FVT-004: the assigned adviser can review every version; others cannot.
        assertEquals(2,getJson("/api/tracking/"+submission+"/history",adviser).size());
        mvc.perform(get("/api/tracking/"+submission+"/history").header("Authorization",bearer(otherAdviser))).andExpect(status().isForbidden());
        mvc.perform(get("/api/tracking/"+submission+"/history").header("Authorization",bearer(outsider))).andExpect(status().isForbidden());
        // AFR (replacement design): the adviser receives a notice for each submission and replacement.
        var adviserNotices=notices(adviser);
        assertTrue(adviserNotices.stream().anyMatch(m->m.contains("submitted QA Chapter 1")),adviserNotices::toString);
        assertTrue(adviserNotices.stream().anyMatch(m->m.contains("replaced QA Chapter 1")),adviserNotices::toString);
        // RSA-002 / RSA-004: analytics change immediately and the replacement is not double-counted.
        var after=getJson("/api/tracking",coordinator).get("summary");
        assertEquals(before.path("SUBMITTED_ON_TIME").asInt()+1,after.path("SUBMITTED_ON_TIME").asInt(),"RSA-002 on-time count");
        var rows=getJson("/api/tracking",coordinator).get("rows");
        long chapterRows=StreamSupport.stream(rows.spliterator(),false).filter(r->r.get("deliverableId").asLong()==id).count();
        assertEquals(3,chapterRows,"one row per enrolled student, replacements not duplicated");
        assertEquals(chapterRows-1,StreamSupport.stream(rows.spliterator(),false).filter(r->r.get("deliverableId").asLong()==id&&"AWAITING_SUBMISSION".equals(r.get("status").asText())).count(),"RSA-004 pending count");
        // The adviser's analytics are limited to their own group.
        var adviserRows=getJson("/api/tracking",adviser).get("rows");
        assertTrue(StreamSupport.stream(adviserRows.spliterator(),false).allMatch(r->r.get("groupId").asLong()==group.getId()));
    }
    // Coordinator: edit, move and delete without dead ends.
    long newGroup(String code,String title)throws Exception{
        var body=Map.of("code",code,"title",title,"subjectCode","IT411","academicTerm",TERM);
        var result=mvc.perform(post("/api/groups").header("Authorization",bearer(coordinator)).contentType("application/json").content(json.writeValueAsString(body))).andExpect(status().isOk()).andReturn();
        return json.readTree(result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8)).get("data").get("id").asLong();
    }
    @Test void COORD_moveStudentToAnotherGroupInOneStepKeepingHistory()throws Exception{
        long id=requirement(null,"QA Before Move",manila().plusDays(5),null);
        long submission=submit(student,id,"https://github.com/qa/before-move");
        long bravo=newGroup("GRP-QB","Team Bravo");
        // Adding someone who is already in a group used to fail; now it moves them, and unassigned students are simply added.
        mvc.perform(post("/api/groups/"+bravo+"/students/move").header("Authorization",bearer(coordinator)).contentType("application/json")
            .content(json.writeValueAsString(List.of(studentEnrollment.getId(),outsiderEnrollment.getId()))))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.students.length()").value(2));
        var all=getJson("/api/groups",coordinator).get("data");
        var members=new HashMap<Long,List<Long>>();
        for(var g:all){var ids=new ArrayList<Long>();g.get("students").forEach(s->ids.add(s.get("id").asLong()));members.put(g.get("id").asLong(),ids);}
        assertFalse(members.get(group.getId()).contains(studentEnrollment.getId()),"removed from the old group");
        assertTrue(members.get(bravo).containsAll(List.of(studentEnrollment.getId(),outsiderEnrollment.getId())));
        var studentNotices=notices(student);
        assertTrue(studentNotices.contains("You were moved from Team QA to Team Bravo — "+TERM+". Your submission history is preserved."),studentNotices::toString);
        assertTrue(notices(outsider).stream().anyMatch(m->m.startsWith("You were assigned to Team Bravo — ")));
        // The earlier submission and its versions are still there.
        assertEquals(1,getJson("/api/tracking/"+submission+"/history",student).size());
        // Moving again is harmless, advisers cannot move students, and subject/term rules still apply.
        mvc.perform(post("/api/groups/"+bravo+"/students/move").header("Authorization",bearer(coordinator)).contentType("application/json").content("["+studentEnrollment.getId()+"]")).andExpect(status().isOk());
        mvc.perform(post("/api/groups/"+bravo+"/students/move").header("Authorization",bearer(adviser)).contentType("application/json").content("["+studentEnrollment.getId()+"]")).andExpect(status().isForbidden());
        var other=new Subject();other.setCode("IT332");other.setName("Capstone and Research 1");subjects.save(other);
        var otherGroup=new ProjectGroup();otherGroup.setTitle("Elsewhere");otherGroup.setCode("GRP-X");otherGroup.setSubject(other);otherGroup.setAcademicTerm(TERM);groups.saveAndFlush(otherGroup);
        mvc.perform(post("/api/groups/"+otherGroup.getId()+"/students/move").header("Authorization",bearer(coordinator)).contentType("application/json").content("["+studentEnrollment.getId()+"]"))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("different subject or term")));
    }
    @Test void COORD_archivedRequirementCanBeRestored()throws Exception{
        var due=manila().plusDays(4).withSecond(0);
        long id=requirement(null,"QA Restorable",due,null);
        var archive=Map.of("id",id,"subjectId",subject.getId(),"term",TERM,"name","QA Restorable","dueAt",due.toString(),"active",false,"reason","Archived");
        mvc.perform(post("/api/academic/requirements").header("Authorization",bearer(coordinator)).contentType("application/json").content(json.writeValueAsString(archive))).andExpect(status().isOk());
        assertTrue(StreamSupport.stream(getJson("/api/tracking",student).get("rows").spliterator(),false).noneMatch(r->r.get("deliverableId").asLong()==id),"archived requirement hidden");
        var restore=new HashMap<String,Object>(archive);restore.put("active",true);restore.put("reason","Restored");
        mvc.perform(post("/api/academic/requirements").header("Authorization",bearer(coordinator)).contentType("application/json").content(json.writeValueAsString(restore))).andExpect(status().isOk());
        assertEquals("AWAITING_SUBMISSION",row(student,id).get("status").asText(),"restored requirement visible again");
        // An empty requirement can be deleted outright; one with submissions must be archived instead.
        long empty=requirement(null,"QA Delete Me",due,null);
        mvc.perform(delete("/api/academic/requirements/"+empty).header("Authorization",bearer(coordinator))).andExpect(status().isOk());
        submit(student,id,"https://github.com/qa/restorable");
        mvc.perform(delete("/api/academic/requirements/"+id).header("Authorization",bearer(coordinator))).andExpect(status().isBadRequest());
    }
    JsonNode send(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,Object body,int expected)throws Exception{
        var result=mvc.perform(request.header("Authorization",bearer(coordinator)).contentType("application/json").content(json.writeValueAsString(body))).andExpect(status().is(expected)).andReturn();
        String text=result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        return text.isEmpty()?null:json.readTree(text);
    }
    @Test void SETUP_addManuallyCreatesNewSubjectsAndSections()throws Exception{
        long id=send(post("/api/academic/subjects"),Map.of("code","cs101","name","Introduction to Computing"),200).get("id").asLong();
        var withSections=getJson("/api/subjects/with-sections",coordinator).get("data");
        assertTrue(StreamSupport.stream(withSections.spliterator(),false).anyMatch(s->s.get("code").asText().equals("CS101")),"new subject listed in Students & sections");
        send(post("/api/academic/sections"),Map.of("subjectId",id,"section","Block A","term",TERM),200);
        assertTrue(StreamSupport.stream(getJson("/api/academic",coordinator).get("sections").spliterator(),false)
            .anyMatch(s->s.get("subjectId").asLong()==id&&s.get("name").asText().equals("Block A")&&s.get("term").asText().equals(TERM)));
        var typo=send(post("/api/academic/subjects"),Map.of("code","IT322","name","Capstone 1"),400);
        assertTrue(typo.get("message").asText().contains("Did you mean IT332"));
        send(post("/api/academic/subjects"),Map.of("code","CS101","name","Again"),400);
    }
    @Test void SETUP_resolvingLegacySectionsPreviewsThenAssignsConnectedSectionsAndGroups()throws Exception{
        var legacyA=new ClassSection();legacyA.setSubject(subject);legacyA.setSection("GO1");sections.save(legacyA);
        var legacyB=new ClassSection();legacyB.setSubject(subject);legacyB.setSection("G02");sections.save(legacyB);
        var oldTeam=new ProjectGroup();oldTeam.setTitle("Legacy Team");oldTeam.setCode("GRP-OLD");oldTeam.setSubject(subject);oldTeam.setAdviser(adviser);
        var legacyStudent=users.save(new User("Lee","Legacy","qa-legacy@test.invalid","hash","student"));
        var legacyMate=users.save(new User("Lia","Legacy","qa-legacy2@test.invalid","hash","student"));
        var legacyEnrollment=enroll(legacyStudent,legacyA,"19-0000-001");
        oldTeam.getStudents().add(legacyEnrollment);oldTeam.getStudents().add(enroll(legacyMate,legacyB,"19-0000-002"));groups.saveAndFlush(oldTeam);
        var emptyGroup=new ProjectGroup();emptyGroup.setTitle("Empty Legacy");emptyGroup.setCode("GRP-EMPTY");emptyGroup.setSubject(subject);groups.saveAndFlush(emptyGroup);
        // The catalog shows the termless sections with their student counts.
        assertTrue(StreamSupport.stream(getJson("/api/academic",coordinator).get("sections").spliterator(),false).anyMatch(s->s.get("id").asLong()==legacyA.getId()&&s.get("term").isNull()&&s.get("students").asInt()==1));
        // Preview: lists both connected sections and the team, warns about legacy names, saves nothing.
        var preview=send(put("/api/academic/sections/"+legacyA.getId()+"/term"),Map.of("term",TERM,"preview",true),200);
        assertEquals(2,preview.get("sections").size());assertEquals("GRP-OLD",preview.get("groups").get(0).get("code").asText());
        assertTrue(preview.get("warnings").size()>=1,"legacy names are flagged");
        assertNull(sections.findById(legacyB.getId()).orElseThrow().getAcademicTerm(),"preview saves nothing");
        // Confirm: the legacy names are accepted and everything connected gets the term.
        send(put("/api/academic/sections/"+legacyA.getId()+"/term"),Map.of("term",TERM),200);
        assertEquals(TERM,sections.findById(legacyB.getId()).orElseThrow().getAcademicTerm());
        assertEquals(TERM,groups.findById(oldTeam.getId()).orElseThrow().getAcademicTerm());
        send(put("/api/academic/sections/"+legacyA.getId()+"/term"),Map.of("term","2026-2027 / 2"),400);
        // Issue 1.1/1.2: the legacy student can now join a new group, and new students can be enrolled in the legacy section.
        long yellow=newGroup("GRP-YELLOW","Yellow");
        send(post("/api/groups/"+yellow+"/students/move"),List.of(legacyEnrollment.getId()),200);
        var newcomer=users.save(new User("Nia","New","qa-new@test.invalid","hash","student"));
        send(post("/api/subjects/sections/"+legacyA.getId()+"/enroll"),Map.of("userId",newcomer.getId()),200);
        // An empty legacy group gets its term from Edit group; afterwards the term is fixed.
        send(put("/api/groups/"+emptyGroup.getId()),Map.of("academicTerm",TERM),200);
        assertEquals(TERM,groups.findById(emptyGroup.getId()).orElseThrow().getAcademicTerm());
        send(put("/api/groups/"+emptyGroup.getId()),Map.of("academicTerm","2026-2027 / 2"),400);
    }
    @Test void FVT_studentCannotSubmitForAGroupTheyAreNotIn()throws Exception{
        long id=requirement(null,"QA Guarded",manila().plusDays(5),null);
        mvc.perform(post("/api/tracking/submit").header("Authorization",bearer(outsider)).contentType("application/json")
            .content(json.writeValueAsString(Map.of("googleDocUrl","https://github.com/qa/x","groupId",group.getId(),"deliverableId",id)))).andExpect(status().isForbidden());
    }
}
