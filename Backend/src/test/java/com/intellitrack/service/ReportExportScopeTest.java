package com.intellitrack.service;

import com.intellitrack.controller.GoogleWorkspaceController;
import com.intellitrack.dto.TrackingRow;
import com.intellitrack.entity.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ReportExportScopeTest {
    GoogleWorkspaceService google;TrackingService tracking;AccessService access;TrackingSummaryService summaries;WorkspaceHistoryService history;
    GoogleWorkspaceController controller;User user;
    static final String TERM="2026-2027 / 1";
    TrackingRow row(Long id,String section,Long subject,Long requirement){
        return new TrackingRow(id,id,"S"+id,"Student "+id,section,subject,"IT"+subject,TERM,null,"Unassigned",null,"Unassigned",
            requirement,requirement==null?null:"Proposal",null,null,null,null,requirement==null?null:"OVERDUE",null,null,true,true,null);
    }
    @BeforeEach void setup(){
        google=mock(GoogleWorkspaceService.class);tracking=mock(TrackingService.class);access=mock(AccessService.class);
        summaries=mock(TrackingSummaryService.class);history=mock(WorkspaceHistoryService.class);
        user=new User("Test","Coordinator","test@example.test","hash","coordinator");user.setId(7L);
        when(access.current()).thenReturn(user);
        controller=new GoogleWorkspaceController(google,tracking,access,summaries);
        // The controller field-injects its history service; set it as Spring would.
        org.springframework.test.util.ReflectionTestUtils.setField(controller,"history",history);
    }
    @Test void exportWritesTheWholeSubjectIncludingClasslistStudentsWhateverTheOnScreenFilters() {
        var g1=row(1L,"G1",411L,5L);var g2=row(2L,"G2",411L,5L);var notYetAssigned=row(3L,"G2",411L,null);var otherSubject=row(4L,"G1",332L,6L);
        var all=List.of(g1,g2,notYetAssigned,otherSubject);
        var filters=Map.of("subject","411","term",TERM,"section","G1","status","OVERDUE");
        var scope=Map.of("subject","411","term",TERM);var subjectRows=List.of(g1,g2,notYetAssigned);
        var counts=Map.<String,Object>of("expected",2L);
        var explanation=Map.<String,Object>of("source","Computed summary","text","Two assignments.","notice","AI unavailable.");
        when(tracking.rowsWithRoster(user)).thenReturn(all);
        when(tracking.summary(subjectRows)).thenReturn(counts);
        when(summaries.summarize(7L,"coordinator",List.of(g1,g2))).thenReturn(explanation);
        when(google.export(user,subjectRows,scope,counts,explanation)).thenReturn(Map.of("url","report"));
        assertEquals("report",controller.export(filters).get("url"));
        verify(history).save(user,"REPORT_EXPORT",scope,subjectRows,Map.of("url","report"));
        // The AI explanation only sees real student-requirement assignments, not roster placeholders.
        verify(summaries).summarize(7L,"coordinator",List.of(g1,g2));
        verifyNoMoreInteractions(summaries);
    }
    @Test void subjectAndTermComeFromTheScreenWhenNotChosenExplicitly() {
        var a=row(1L,"G1",411L,5L);var all=List.of(a);
        when(tracking.rowsWithRoster(user)).thenReturn(all);
        when(tracking.filter(all,Map.of())).thenReturn(all);
        when(google.export(any(),any(),any(),any(),any())).thenReturn(Map.of("url","report"));
        controller.export(Map.of());
        verify(google).export(eq(user),eq(all),eq(Map.of("subject","411","term",TERM)),any(),any());
    }
    @Test void mixedSubjectsOnScreenAreRefusedBeforeAnythingIsWritten() {
        var all=List.of(row(1L,"G1",411L,5L),row(2L,"G1",332L,6L));
        when(tracking.rowsWithRoster(user)).thenReturn(all);
        when(tracking.filter(all,Map.of())).thenReturn(all);
        assertThrows(IllegalArgumentException.class,()->controller.export(Map.of()));
        verifyNoInteractions(google,history);
    }
}
