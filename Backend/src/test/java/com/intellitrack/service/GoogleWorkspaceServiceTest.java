package com.intellitrack.service;

import com.intellitrack.entity.*;
import com.intellitrack.repository.GoogleConnectionRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.security.access.AccessDeniedException;
import java.net.http.*;
import java.time.Instant;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class GoogleWorkspaceServiceTest {
    GoogleWorkspaceService service;GoogleConnectionRepository repo;TokenCipher cipher;HttpClient http;
    Map<String,GoogleConnection> records;
    @BeforeEach void setup()throws Exception {
        repo=mock(GoogleConnectionRepository.class);records=new HashMap<>();
        when(repo.findById(anyString())).thenAnswer(i->Optional.ofNullable(records.get(i.getArgument(0))));
        when(repo.save(any())).thenAnswer(i->{GoogleConnection c=i.getArgument(0);records.put(c.getId(),c);return c;});
        when(repo.findByStateHash(anyString())).thenAnswer(i->records.values().stream().filter(c->Objects.equals(c.getStateHash(),i.getArgument(0))).findFirst());
        cipher=new TokenCipher(Base64.getEncoder().encodeToString(new byte[32]));
        service=new GoogleWorkspaceService(repo,cipher,new ObjectMapper());
        ReflectionTestUtils.setField(service,"clientId","test-client");ReflectionTestUtils.setField(service,"clientSecret","test-secret");
        ReflectionTestUtils.setField(service,"redirectUri","https://example.test/api/google/callback");ReflectionTestUtils.setField(service,"reportOwner","");
        http=mock(HttpClient.class);ReflectionTestUtils.setField(service,"http",http);
    }
    User user(String role){var u=new User("Test","User","user@example.test","hash",role);u.setId(7L);return u;}
    @Test void importErrorsGiveSpecificGuidanceWithoutEchoingProviderDetails(){
        var sheets=HttpRequest.newBuilder(java.net.URI.create("https://sheets.googleapis.com/v4/spreadsheets/test")).build();
        assertTrue(service.googleFailure(sheets,400,"{\"error\":{\"message\":\"Unable to parse range: private-tab\"}}").contains("exact tab name"));
        assertFalse(service.googleFailure(sheets,400,"{\"error\":{\"message\":\"Unable to parse range: private-tab\"}}").contains("private-tab"));
        assertTrue(service.googleFailure(sheets,400,"{\"error\":{\"message\":\"This operation is not supported for this document\"}}").contains("Save as Google Sheets"));
        var token=HttpRequest.newBuilder(java.net.URI.create("https://oauth2.googleapis.com/token")).build();
        assertTrue(service.googleFailure(token,400,"{\"error\":\"invalid_grant\"}").contains("expired or was revoked"));
        assertFalse(service.googleFailure(sheets,400,"SECRET RESPONSE").contains("SECRET"));
    }
    @Test void toolConsentIsRoleScopedAndNeverIncludesGmail(){
        var url=service.start(user("coordinator"),"coordinator-tools").get("url");
        assertTrue(url.contains("calendar.app.created"));assertTrue(url.contains("spreadsheets.readonly"));assertTrue(url.contains("drive.file"));assertFalse(url.contains("gmail.send"));
        assertThrows(AccessDeniedException.class,()->service.start(user("student"),"coordinator-tools"));
        assertFalse(service.start(user("student"),"student-tools").get("url").contains("drive.file"));
    }
    @SuppressWarnings("unchecked")
    @Test void oneConsentConnectsCoordinatorTools()throws Exception{
        var start=service.start(user("coordinator"),"coordinator-tools");
        var pending=records.get("7:coordinator-tools");when(repo.findByStateHash(anyString())).thenReturn(Optional.of(pending));
        when(http.send(any(HttpRequest.class),any(HttpResponse.BodyHandler.class))).thenAnswer(i->{
            HttpRequest req=i.getArgument(0);HttpResponse<String> res=mock(HttpResponse.class);when(res.statusCode()).thenReturn(200);
            when(res.body()).thenReturn(req.uri().getPath().equals("/token")?"{\"access_token\":\"access\",\"refresh_token\":\"refresh\",\"scope\":\"https://www.googleapis.com/auth/calendar.app.created https://www.googleapis.com/auth/spreadsheets.readonly https://www.googleapis.com/auth/drive.metadata.readonly https://www.googleapis.com/auth/drive.file\"}":"{\"email\":\"user@example.test\",\"email_verified\":true}");return res;
        });
        assertThrows(AccessDeniedException.class,()->service.finish(user("student"),start.get("state"),"code"));
        service.finish(user("coordinator"),start.get("state"),"code");
        for(String purpose:List.of("calendar","imports","reports")){assertTrue(service.connected(7L,purpose));assertEquals("user@example.test",records.get("7:"+purpose).getGoogleEmail());}
        assertFalse(service.connected(7L,"mail"));
    }
    @Test void importConnectionUsesReadOnlyScopeAndRejectsStudents(){
        assertTrue(service.start(user("coordinator"),"imports").get("url").contains("spreadsheets.readonly"));
        assertThrows(AccessDeniedException.class,()->service.start(user("student"),"imports"));
        assertThrows(AccessDeniedException.class,()->service.classlistRows(user("adviser"),"https://docs.google.com/spreadsheets/d/test",null));
        verifyNoInteractions(http);
    }
    @Test void spreadsheetLinksCannotSelectAnArbitraryNetworkHost(){
        assertEquals("abc_123-xyz",GoogleWorkspaceService.spreadsheetId("https://docs.google.com/spreadsheets/d/abc_123-xyz/edit#gid=0"));
        for(String url:List.of("http://localhost/file","https://docs.google.com.evil.test/spreadsheets/d/id","https://user@docs.google.com/spreadsheets/d/id","https://docs.google.com:444/spreadsheets/d/id","https://docs.google.com/document/d/id"))
            assertThrows(IllegalArgumentException.class,()->GoogleWorkspaceService.spreadsheetId(url));
    }
    @SuppressWarnings("unchecked")
    @Test void simultaneousDeadlinesKeepSeparateGoogleEventIds()throws Exception{
        var c=new GoogleConnection();c.setId("7:calendar");c.setCalendarId("calendar");c.setEncryptedRefreshToken(cipher.encrypt("refresh"));records.put(c.getId(),c);
        List<String> updates=new ArrayList<>();
        when(http.send(any(HttpRequest.class),any(HttpResponse.BodyHandler.class))).thenAnswer(i->{
            HttpRequest req=i.getArgument(0);HttpResponse<String> response=mock(HttpResponse.class);when(response.statusCode()).thenReturn(200);
            when(response.body()).thenReturn(req.uri().getPath().equals("/token")?"{\"access_token\":\"access\"}":"{}");
            if(req.method().equals("PUT"))updates.add(req.uri().getPath());return response;
        });
        var due=java.time.LocalDateTime.of(2026,11,5,23,59);
        var rows=List.of(new GoogleWorkspaceService.CalendarDeadline(10L,"IT332","SDD","2026-2027 / 1",due),new GoogleWorkspaceService.CalendarDeadline(11L,"IT332","SRS","2026-2027 / 1",due));
        assertEquals(2,service.syncDeadlines(user("student"),rows).get("synced"));
        service.syncDeadlines(user("student"),rows);
        assertEquals(4,updates.size());assertEquals(2,new HashSet<>(updates).size());
    }
    @SuppressWarnings("unchecked")
    @Test void driveBrowserUsesOwnConnectionAndRestrictsMimeType()throws Exception{
        var c=new GoogleConnection();c.setId("7:imports");c.setEncryptedRefreshToken(cipher.encrypt("refresh"));records.put(c.getId(),c);
        when(http.send(any(HttpRequest.class),any(HttpResponse.BodyHandler.class))).thenAnswer(i->{
            HttpRequest req=i.getArgument(0);HttpResponse<String> response=mock(HttpResponse.class);when(response.statusCode()).thenReturn(200);
            if(req.uri().getPath().equals("/token"))when(response.body()).thenReturn("{\"access_token\":\"access\"}");
            else {
                assertEquals("www.googleapis.com",req.uri().getHost());assertEquals("/drive/v3/files",req.uri().getPath());
                String query=java.net.URLDecoder.decode(req.uri().getRawQuery(),java.nio.charset.StandardCharsets.UTF_8);
                assertTrue(query.contains("mimeType = 'application/vnd.google-apps.spreadsheet'"));assertTrue(query.contains("pageToken=next"));
                assertTrue(query.contains("name contains 'Class\\'s'"));
                when(response.body()).thenReturn("{\"files\":[{\"id\":\"abc\",\"name\":\"Classlist\"}],\"nextPageToken\":\"more\"}");
            }return response;
        });
        var result=service.classlistFiles(user("coordinator"),"Class's","next");assertEquals("more",result.get("nextPageToken"));
        assertThrows(AccessDeniedException.class,()->service.classlistFiles(user("student"),"",""));
    }
    @Test void diagnosticsIdentifyMissingSettingsWithoutRevealingSecrets(){
        assertTrue(service.configurationProblems().isEmpty());
        ReflectionTestUtils.setField(service,"redirectUri","");
        assertTrue(service.configurationProblems().get(0).contains("GOOGLE_WORKSPACE_REDIRECT_URI"));
        assertFalse(service.configurationProblems().toString().contains("test-secret"));
        assertFalse(new TokenCipher(Base64.getEncoder().encodeToString(new byte[31])).configured());
        var trimmed=new TokenCipher("  "+Base64.getEncoder().encodeToString(new byte[32])+"\n");
        assertEquals("token",trimmed.decrypt(trimmed.encrypt("token")));
    }
    @SuppressWarnings("unchecked")
    @Test void importsPrivateSheetWithEncodedWorksheetAndPreservesFormattedIds()throws Exception{
        var c=new GoogleConnection();c.setId("7:imports");c.setEncryptedRefreshToken(cipher.encrypt("refresh"));records.put(c.getId(),c);
        when(http.send(any(HttpRequest.class),any(HttpResponse.BodyHandler.class))).thenAnswer(i->{
            HttpRequest req=i.getArgument(0);HttpResponse<String> response=mock(HttpResponse.class);when(response.statusCode()).thenReturn(200);
            if(req.uri().getPath().equals("/token"))when(response.body()).thenReturn("{\"access_token\":\"access\"}");
            else {
                assertEquals("sheets.googleapis.com",req.uri().getHost());
                assertTrue(req.uri().getPath().contains("'Class List'!A1:G5002"));
                assertEquals("Bearer access",req.headers().firstValue("Authorization").orElseThrow());
                when(response.body()).thenReturn("{\"values\":[[\"Student ID\",\"Full Name\"],[\"001-002\",\"Test Student\"]]}");
            }
            return response;
        });
        var rows=service.classlistRows(user("coordinator"),"https://docs.google.com/spreadsheets/d/test","Class List");
        try(var workbook=new org.apache.poi.xssf.usermodel.XSSFWorkbook(new SpreadsheetImportFile(rows).getInputStream())){
            assertEquals("001-002",workbook.getSheetAt(0).getRow(1).getCell(0).getStringCellValue());
            assertEquals("Full Name",workbook.getSheetAt(0).getRow(0).getCell(1).getStringCellValue());
        }
    }
    @Test void connectUsesStateAndPkceAndCannotCrossRoles(){
        var result=service.start(user("student"),"calendar");
        assertTrue(result.get("url").contains("code_challenge_method=S256"));
        assertTrue(result.get("url").contains("calendar.app.created"));
        assertNotEquals(result.get("state"),records.get("7:calendar").getStateHash());
        assertThrows(AccessDeniedException.class,()->service.start(user("student"),"reports"));
        assertTrue(service.start(user("coordinator"),"calendar").get("url").contains("calendar.app.created"));
        // Every role can keep a deadline calendar; Drive access stays staff-only.
        assertTrue(service.start(user("adviser"),"calendar").get("url").contains("calendar.app.created"));
        assertTrue(service.start(user("administrator"),"calendar").get("url").contains("calendar.app.created"));
        assertThrows(AccessDeniedException.class,()->service.start(user("adviser"),"reports"));
        assertThrows(AccessDeniedException.class,()->service.start(user("adviser"),"imports"));
    }
    @Test void adviserAndAdministratorToolBundlesIncludeCalendar(){
        var adviser=service.start(user("adviser"),"adviser-tools").get("url");
        assertTrue(adviser.contains("calendar.app.created"));assertFalse(adviser.contains("drive.file"));assertFalse(adviser.contains("spreadsheets.readonly"));
        var admin=service.start(user("administrator"),"administrator-tools").get("url");
        assertTrue(admin.contains("calendar.app.created"));assertTrue(admin.contains("spreadsheets.readonly"));assertTrue(admin.contains("drive.file"));assertFalse(admin.contains("gmail.send"));
        assertThrows(AccessDeniedException.class,()->service.start(user("adviser"),"coordinator-tools"));
    }
    @Test void wrongUserAndExpiredStateAreRejectedBeforeNetwork(){
        var result=service.start(user("student"),"calendar");
        assertThrows(AccessDeniedException.class,()->service.finish(8L,result.get("state"),"code"));
        records.get("7:calendar").setStateExpiresAt(Instant.now().minusSeconds(1));
        assertThrows(IllegalArgumentException.class,()->service.finish(7L,result.get("state"),"code"));
        verifyNoInteractions(http);
    }
    @SuppressWarnings("unchecked")
    @Test void successEncryptsRefreshTokenAndConsumesState()throws Exception {
        when(http.send(any(HttpRequest.class),any(HttpResponse.BodyHandler.class))).thenAnswer(i->{
            HttpRequest req=i.getArgument(0);HttpResponse<String> response=mock(HttpResponse.class);when(response.statusCode()).thenReturn(200);
            when(response.body()).thenReturn(req.uri().getPath().equals("/token")?
                "{\"access_token\":\"access\",\"refresh_token\":\"refresh\",\"scope\":\"https://www.googleapis.com/auth/calendar.app.created\"}":
                "{\"email\":\"user@gmail.com\",\"email_verified\":true}");return response;
        });
        var result=service.start(user("student"),"calendar");
        assertEquals("calendar",service.finish(7L,result.get("state"),"code"));
        var saved=records.get("7:calendar");assertNull(saved.getStateHash());assertNull(saved.getEncryptedVerifier());
        assertNotEquals("refresh",saved.getEncryptedRefreshToken());assertEquals("refresh",cipher.decrypt(saved.getEncryptedRefreshToken()));
        assertThrows(IllegalArgumentException.class,()->service.finish(7L,result.get("state"),"code"));
    }
    @SuppressWarnings("unchecked")
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings={"student","coordinator"})
    void repeatedCalendarSyncUpdatesAndArchiveRemovesOnlyAppEvents(String role)throws Exception {
        var c=new GoogleConnection();c.setId("7:calendar");c.setUserId(7L);c.setPurpose("calendar");c.setEncryptedRefreshToken(cipher.encrypt("refresh"));records.put(c.getId(),c);
        String id=GoogleWorkspaceService.eventId(7L,5L);
        var eventExists=new java.util.concurrent.atomic.AtomicBoolean(false);
        List<HttpRequest> requests=new ArrayList<>();
        when(http.send(any(HttpRequest.class),any(HttpResponse.BodyHandler.class))).thenAnswer(i->{
            HttpRequest req=i.getArgument(0);requests.add(req);int status=200;String body="{}";String path=req.uri().getPath();
            if(path.equals("/token"))body="{\"access_token\":\"access\"}";
            else if(path.endsWith("/calendars")&&req.method().equals("POST"))body="{\"id\":\"test-calendar\"}";
            else if(path.endsWith("/events/"+id)&&req.method().equals("PUT"))status=eventExists.get()?200:404;
            else if(path.endsWith("/events")&&req.method().equals("POST"))eventExists.set(true);
            else if(path.endsWith("/events")&&req.method().equals("GET")){
                assertTrue(req.uri().getQuery().contains("privateExtendedProperty=intellitrack=deadline"));
                body=eventExists.get()?"{\"items\":[{\"id\":\""+id+"\"}]}":"{}";
            }
            else if(req.method().equals("DELETE"))eventExists.set(false);
            HttpResponse<String> response=mock(HttpResponse.class);when(response.statusCode()).thenReturn(status);when(response.body()).thenReturn(body);return response;
        });
        var row=new com.intellitrack.dto.TrackingRow(1L,7L,"S1","Student","A",2L,"CAP1","2026-2027 / 1",3L,"Alpha",4L,"Adviser",5L,"Proposal",java.time.LocalDateTime.of(2026,10,10,23,59),null,null,null,"AWAITING_SUBMISSION",null,null,true,true,null);
        service.sync(user(role),List.of(row));
        var changed=row.dueAt().plusDays(7);
        service.syncDeadlines(user(role),List.of(new GoogleWorkspaceService.CalendarDeadline(5L,"CAP1","Proposal",row.academicTerm(),changed)));
        service.sync(user(role),List.of());
        var updates=requests.stream().filter(r->r.method().equals("PUT")).toList();
        var initial=new ObjectMapper().readTree(requestBody(updates.get(0)));
        assertEquals("2026-10-10T23:59:00+08:00",initial.path("start").path("dateTime").asText());
        assertEquals("2026-10-11T00:14:00+08:00",initial.path("end").path("dateTime").asText());
        var inserted=requests.stream().filter(r->r.method().equals("POST")&&r.uri().getPath().endsWith("/events")).findFirst().orElseThrow();
        assertEquals(initial.path("start"),new ObjectMapper().readTree(requestBody(inserted)).path("start"));
        assertTrue(requestBody(updates.get(1)).contains(changed.toString()));
        assertTrue(requestBody(updates.get(1)).contains("+08:00"));
        if(role.equals("coordinator"))assertTrue(requestBody(updates.get(1)).contains("Monitor submissions"));
        assertEquals(1,requests.stream().filter(r->r.method().equals("POST")&&r.uri().getPath().endsWith("/calendars")).count());
        assertEquals(1,requests.stream().filter(r->r.method().equals("POST")&&r.uri().getPath().endsWith("/events")).count());
        assertEquals(2,requests.stream().filter(r->r.method().equals("PUT")).count());
        assertEquals(1,requests.stream().filter(r->r.method().equals("DELETE")).count());
    }
    @SuppressWarnings("unchecked")
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings={"Gemini AI","Computed summary"})
    void reportReusesWorkbookPreservesOtherScopesAndReplacesShrinkingRows(String source)throws Exception {
        var c=new GoogleConnection();c.setId("7:reports");c.setUserId(7L);c.setPurpose("reports");c.setEncryptedRefreshToken(cipher.encrypt("refresh"));records.put(c.getId(),c);
        var json=new ObjectMapper();
        Map<String,String> files=new HashMap<>();Map<String,Map<Integer,String>> tabs=new HashMap<>();
        Map<String,Map<Integer,List<List<Object>>>> contents=new HashMap<>();
        List<String> titles=new ArrayList<>();List<Map<String,Object>> lastBatch=new ArrayList<>();
        when(http.send(any(HttpRequest.class),any(HttpResponse.BodyHandler.class))).thenAnswer(i->{
            HttpRequest req=i.getArgument(0);String path=req.uri().getPath();Map<String,Object> response=new HashMap<>();
            if(path.equals("/token"))response.put("access_token","access");
            else if(path.equals("/drive/v3/files")&&req.method().equals("GET")){
                String q=java.net.URLDecoder.decode(req.uri().getRawQuery(),java.nio.charset.StandardCharsets.UTF_8);
                var match=files.entrySet().stream().filter(e->q.contains(e.getKey())).findFirst();
                response.put("files",match.isPresent()?List.of(Map.of("id",match.get().getValue())):List.of());
            }else if(path.equals("/drive/v3/files")&&req.method().equals("POST")){
                var body=json.readTree(requestBody(req));
                if(body.path("mimeType").asText().endsWith("folder"))response.put("id","folder");
                else {String id="file"+files.size();files.put(body.path("appProperties").path("intellitrackReport").asText(),id);titles.add(body.path("name").asText());tabs.put(id,new LinkedHashMap<>());contents.put(id,new HashMap<>());response.put("id",id);}
            }else if(path.equals("/drive/v3/files/folder"))response.put("trashed",false);
            else if(path.startsWith("/v4/spreadsheets/")){
                String id=path.substring("/v4/spreadsheets/".length()).split("[:/]")[0];
                if(path.endsWith(":batchUpdate")){
                    var body=json.readTree(requestBody(req));
                    lastBatch.clear();lastBatch.addAll((List<Map<String,Object>>)json.readValue(requestBody(req),Map.class).get("requests"));
                    for(var op:body.path("requests")){
                        if(op.has("addSheet")){var props=op.path("addSheet").path("properties");tabs.get(id).put(props.path("sheetId").asInt(),props.path("title").asText());}
                        if(op.has("updateCells")&&op.path("updateCells").path("fields").asText().contains("userEnteredValue")){
                            var update=op.path("updateCells");assertEquals("userEnteredValue,note,textFormatRuns",update.path("fields").asText());assertFalse(update.path("range").has("endRowIndex"));
                            List<List<Object>> values=new ArrayList<>();
                            for(var row:update.path("rows")){List<Object> cells=new ArrayList<>();for(var cell:row.path("values")){var value=cell.path("userEnteredValue");assertFalse(value.has("formulaValue"));cells.add(value.has("numberValue")?value.get("numberValue").numberValue():value.path("stringValue").asText());}values.add(cells);}
                            contents.get(id).put(update.path("range").path("sheetId").asInt(),values);
                        }
                    }
                }else if(path.contains("/values/")){
                    String name=path.substring(path.indexOf("/values/")+8).replace("'","");
                    int sheet=tabs.get(id).entrySet().stream().filter(e->e.getValue().equals(name)).findFirst().orElseThrow().getKey();
                    response.put("values",contents.get(id).getOrDefault(sheet,List.of()));
                }else response.put("sheets",tabs.get(id).entrySet().stream().map(e->Map.of("properties",Map.of("sheetId",e.getKey(),"title",e.getValue()))).toList());
            }else fail("Unexpected request "+req.method()+" "+path);
            HttpResponse<String> res=mock(HttpResponse.class);when(res.statusCode()).thenReturn(200);when(res.body()).thenReturn(json.writeValueAsString(response));return res;
        });
        var insight=Map.<String,Object>of("source",source,"text","=untrusted text\nTracking explanation.","notice","Selected data only.");
        var first=reportRow(1L,"G1",2L,"2026-2027 / 1");var second=reportRow(2L,"G1",2L,"2026-2027 / 1");
        var g1=Map.of("section","G1");var g2=Map.of("section","G2");
        var firstResult=service.export(user("coordinator"),List.of(first,second),g1,Map.of("expected",2),insight);
        service.export(user("coordinator"),List.of(reportRow(3L,"G2",2L,"2026-2027 / 1")),g2,Map.of("expected",1),insight);
        var again=service.export(user("coordinator"),List.of(first),g1,Map.of("expected",1),insight);
        assertEquals(firstResult.get("url"),again.get("url"));assertEquals(1,files.size());
        assertEquals(Set.of("G1","G2","Groups","Summary"),new HashSet<>(tabs.get("file0").values()));
        var g1Data=contents.get("file0").get(0);assertEquals(5,g1Data.size());assertEquals("=SUM(1,1)",g1Data.get(4).get(0));
        int summaryId=tabs.get("file0").entrySet().stream().filter(e->e.getValue().equals("Summary")).findFirst().orElseThrow().getKey();
        var sums=contents.get("file0").get(summaryId);
        assertTrue(sums.contains(List.of("G1","Explanation source",source)));assertTrue(sums.contains(List.of("G2","Explanation source",source)));
        assertTrue(sums.contains(List.of("G1","Tracking explanation",insight.get("text"))));
        assertEquals(1,sums.stream().filter(row->row.equals(List.of("G1","Expected submissions",1))).count());
        assertTrue(lastBatch.toString().contains("WRAP"));assertTrue(lastBatch.toString().contains("pixelSize=760"));
        assertTrue(lastBatch.toString().contains("frozenColumnCount=1"));
        assertEquals(1,lastBatch.stream().filter(op->op.get("updateCells") instanceof Map<?,?> update && "note,textFormatRuns".equals(update.get("fields"))).count());
        service.export(user("coordinator"),List.of(first),Map.of("section","G1","status","OVERDUE"),Map.of(),insight);
        assertEquals(1,files.size());assertEquals(5,tabs.get("file0").size());
        service.export(user("coordinator"),List.of(reportRow(4L,"G1",2L,"2026-2027 / 2")),g1,Map.of(),insight);
        service.export(user("coordinator"),List.of(reportRow(5L,"G1",3L,"2026-2027 / 1")),g1,Map.of(),insight);
        assertEquals(3,files.size());assertTrue(titles.get(0).contains("CAP2 | 2026-2027 | Semester 1"));
        assertThrows(IllegalArgumentException.class,()->service.export(user("coordinator"),List.of(first,reportRow(6L,"G1",3L,"2026-2027 / 1")),g1,Map.of(),insight));
        assertEquals(3,files.size());
    }
    private com.intellitrack.dto.TrackingRow reportRow(Long id,String section,Long subject,String term){return new com.intellitrack.dto.TrackingRow(id,id,"S"+id,"=SUM(1,1)",section,subject,"CAP"+subject,term,id,"Alpha",4L,"Adviser",5L,"Proposal",null,null,null,null,"OVERDUE",null,null,true,true,null);}
    @Test void compactReportKeepsRequirementsTogetherAndIdentifiesGroupMembers(){
        var first=reportRow(1L,"G01",2L,"2026-2027 / 1");
        var second=new com.intellitrack.dto.TrackingRow(1L,1L,"S1","=SUM(1,1)","G01",2L,"CAP2",first.academicTerm(),1L,"Alpha",4L,"Adviser",6L,"Design",null,10L,java.time.LocalDateTime.of(2026,11,1,12,0),null,"SUBMITTED_ON_TIME","SUBMITTED_LATE",null,true,true,null);
        var rows=List.of(first,second);var matrix=ReportPresentation.matrix(rows,"All Students","Today","CAP2");
        assertEquals(5,matrix.size());assertEquals(7,matrix.get(3).size());
        assertTrue(matrix.get(4).contains("On time *"));assertTrue(matrix.get(4).contains("Overdue"));
        var groups=ReportPresentation.groups(rows,"All Students","Today");
        assertEquals(2,groups.size());assertEquals("Alpha",groups.get(1).get(2));
        assertEquals("Adviser",groups.get(1).get(3));assertEquals("=SUM(1,1) (G01)",groups.get(1).get(4));
        assertEquals(1,groups.get(1).get(5));assertEquals("1 / 2",groups.get(1).get(6));
    }
    @Test void reportTabNamesAreStableAndDoNotCollideWithReservedOrSanitizedNames(){
        assertEquals("G1",GoogleWorkspaceService.reportTab(Map.of("section","G1")));
        assertNotEquals("Summary",GoogleWorkspaceService.reportTab(Map.of("section","Summary")));
        assertNotEquals(GoogleWorkspaceService.reportTab(Map.of("section","A/B")),GoogleWorkspaceService.reportTab(Map.of("section","A_B")));
        assertEquals(GoogleWorkspaceService.reportTab(Map.of("section","G1","status","OVERDUE","group","2")),GoogleWorkspaceService.reportTab(Map.of("group","2","status","OVERDUE","section","G1","subject","3")));
    }
    private String requestBody(HttpRequest request)throws Exception {
        var result=new java.util.concurrent.CompletableFuture<String>();var bytes=new java.io.ByteArrayOutputStream();
        request.bodyPublisher().orElseThrow().subscribe(new java.util.concurrent.Flow.Subscriber<java.nio.ByteBuffer>(){
            public void onSubscribe(java.util.concurrent.Flow.Subscription subscription){subscription.request(Long.MAX_VALUE);}
            public void onNext(java.nio.ByteBuffer buffer){byte[] chunk=new byte[buffer.remaining()];buffer.get(chunk);bytes.writeBytes(chunk);}
            public void onError(Throwable error){result.completeExceptionally(error);}
            public void onComplete(){result.complete(bytes.toString(java.nio.charset.StandardCharsets.UTF_8));}
        });
        return result.get(5,java.util.concurrent.TimeUnit.SECONDS);
    }
}
