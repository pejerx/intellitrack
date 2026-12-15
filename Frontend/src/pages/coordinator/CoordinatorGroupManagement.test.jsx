import React,{act} from 'react';
import {createRoot} from 'react-dom/client';
import {Simulate} from 'react-dom/test-utils';
import {MemoryRouter} from 'react-router-dom';
import CoordinatorGroupManagement from './CoordinatorGroupManagement';
import api from '../../services/ApiService';
jest.mock('../../services/ApiService',()=>({getGroups:jest.fn(),getAllUsers:jest.fn(),getAllStudentEnrollments:jest.fn(),requestJson:jest.fn(),moveStudentsToGroup:jest.fn(),assignAdviserToGroup:jest.fn()}));
test('active groups can be searched without exposing retired outcome controls',async()=>{
 global.IS_REACT_ACT_ENVIRONMENT=true;
 api.getGroups.mockResolvedValue([{id:1,code:'Alpha',title:'Alpha',academicTerm:'2027-2028 / 1',students:[]},{id:2,code:'Old',title:'Archived group',semesterArchived:true,students:[]}]);
 api.getAllUsers.mockResolvedValue([]);api.getAllStudentEnrollments.mockResolvedValue([]);api.requestJson.mockResolvedValue([]);
 const container=document.createElement('div'),root=createRoot(container);
 try {
  await act(async()=>root.render(<MemoryRouter future={{v7_startTransition:true,v7_relativeSplatPath:true}}><CoordinatorGroupManagement/></MemoryRouter>));
  expect(container.textContent).toContain('Alpha');
  expect(container.textContent).not.toContain('Archived group');
  expect(container.textContent).not.toContain('Group progression');
  await act(async()=>Simulate.change(container.querySelector('input[type="search"]'),{target:{value:'missing'}}));
  expect(container.textContent).toContain('No groups match your search.');
 } finally {act(()=>root.unmount());}
});

test('selecting a student from another group moves them in one save without a full-page reload',async()=>{
 global.IS_REACT_ACT_ENVIRONMENT=true;
 const term='2026-2027 / 1',sam={id:11,fullName:'Sam Student',studentId:'21-1',subjectCode:'IT411',sectionName:'G1',academicTerm:term};
 const groups=[{id:1,code:'GRP-A',title:'Alpha',subjectCode:'IT411',academicTerm:term,students:[sam]},{id:2,code:'GRP-B',title:'Bravo',subjectCode:'IT411',academicTerm:term,students:[]}];
 api.getGroups.mockResolvedValue(groups);api.getAllUsers.mockResolvedValue([]);api.getAllStudentEnrollments.mockResolvedValue([sam]);api.requestJson.mockResolvedValue([]);
 api.moveStudentsToGroup.mockResolvedValue({});
 const confirm=jest.spyOn(window,'confirm');
 const container=document.createElement('div'),root=createRoot(container);
 try {
  await act(async()=>root.render(<MemoryRouter future={{v7_startTransition:true,v7_relativeSplatPath:true}}><CoordinatorGroupManagement/></MemoryRouter>));
  const bravoRow=[...container.querySelectorAll('tbody tr')].find(r=>r.textContent.includes('GRP-B'));
  await act(async()=>Simulate.click([...bravoRow.querySelectorAll('button')].find(b=>b.textContent.includes('Members'))));
  expect(container.textContent).toContain('In GRP-A — select to move here');
  await act(async()=>Simulate.click([...container.querySelectorAll('div')].find(d=>d.textContent.startsWith('Sam Student')&&d.onclick!==undefined&&d.style.cursor==='pointer')));
  expect(confirm).not.toHaveBeenCalled();
  expect(container.textContent).toContain('Will be moved from GRP-A');
  await act(async()=>Simulate.click([...container.querySelectorAll('button')].find(b=>b.textContent.includes('Save Assignments'))));
  expect(api.moveStudentsToGroup).toHaveBeenCalledWith(2,[11]);
  expect(container.textContent).toContain('1 moved from another group — GRP-B updated.');
  expect(container.textContent).not.toContain('Loading group data');
 } finally {confirm.mockRestore();act(()=>root.unmount());}
});

test('an empty member list explains why and the adviser can be changed from the table',async()=>{
 global.IS_REACT_ACT_ENVIRONMENT=true;
 const term='2026-2027 / 1',legacy={id:15,fullName:'New Student',studentId:'22-1',subjectCode:'IT411',sectionName:'G2',academicTerm:null};
 api.getGroups.mockResolvedValue([{id:8,code:'GRP-006',title:'YELLOW',subjectCode:'IT411',academicTerm:term,students:[]}]);
 api.getAllUsers.mockResolvedValue([{id:3,role:'adviser',firstName:'Ada',lastName:'Adviser'},{id:4,role:'adviser',firstName:'Ben',lastName:'Bautista'}]);
 api.getAllStudentEnrollments.mockResolvedValue([legacy]);api.requestJson.mockResolvedValue([]);api.assignAdviserToGroup.mockResolvedValue({});
 const container=document.createElement('div'),root=createRoot(container);
 try {
  await act(async()=>root.render(<MemoryRouter future={{v7_startTransition:true,v7_relativeSplatPath:true}}><CoordinatorGroupManagement/></MemoryRouter>));
  await act(async()=>Simulate.change(container.querySelector('select[aria-label="Adviser for GRP-006"]'),{target:{value:'4'}}));
  expect(api.assignAdviserToGroup).toHaveBeenCalledWith(8,4);
  expect(container.textContent).toContain('Ben Bautista now advises GRP-006');
  await act(async()=>Simulate.click([...container.querySelectorAll('button')].find(b=>b.textContent.includes('Members'))));
  expect(container.textContent).toContain('1 IT411 student is in sections without an academic term');
  expect(container.querySelector('a[href="/coordinator/setup?tab=subjects"]')).toBeTruthy();
  expect([...container.querySelectorAll('button')].find(b=>b.textContent.includes('Save Assignments')).disabled).toBe(true);
 } finally {act(()=>root.unmount());}
});
