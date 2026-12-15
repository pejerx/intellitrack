import React,{act} from 'react';
import {createRoot} from 'react-dom/client';
import {Simulate} from 'react-dom/test-utils';
import {MemoryRouter} from 'react-router-dom';
import AcademicSetup from './AcademicSetup';
import api from '../services/ApiService';
jest.mock('../services/ApiService',()=>({requestJson:jest.fn()}));
jest.mock('../context/AuthContext',()=>({useAuth:()=>({user:{role:'coordinator'}})}));
test('fresh setup creates a subject and selects it for section creation',async()=>{
  global.IS_REACT_ACT_ENVIRONMENT=true;let subjects=[];
  api.requestJson.mockImplementation(async(url,options)=>{
    if(url==='/academic/subjects'){subjects=[{id:9,...JSON.parse(options.body)}];return {id:9};}
    return {subjects,sections:[],groups:[],deliverables:[]};
  });
  const container=document.createElement('div');document.body.appendChild(container);const root=createRoot(container);
  try{
    await act(async()=>root.render(<MemoryRouter future={{v7_startTransition:true,v7_relativeSplatPath:true}}><AcademicSetup/></MemoryRouter>));
    const forms=container.querySelectorAll('form');
    const inputs=forms[0].querySelectorAll('input');
    await act(async()=>{Simulate.change(inputs[0],{target:{value:'CAP1'}});});
    await act(async()=>{Simulate.change(inputs[1],{target:{value:'Capstone 1'}});});
    await act(async()=>{Simulate.submit(forms[0]);});
    expect(api.requestJson).toHaveBeenCalledWith('/academic/subjects',expect.objectContaining({method:'POST',body:JSON.stringify({code:'CAP1',name:'Capstone 1'})}));
    const subject=[...container.querySelectorAll('label')].find(l=>l.textContent.startsWith('SubjectChoose'));
    expect(subject.querySelector('select').value).toBe('9');
    expect([...container.querySelectorAll('button')].find(b=>b.textContent==='Create section').disabled).toBe(false);
    expect(container.querySelector('details.manual-setup')).toBeTruthy();
    expect(container.textContent).toContain('Subjects and sections are created when you import a classlist.');
  }finally{act(()=>root.unmount());container.remove();}
});

test('sections without a term are previewed, confirmed and reported next to the panel',async()=>{
  global.IS_REACT_ACT_ENVIRONMENT=true;let assigned=false;const calls=[];
  const subjects=[{id:1,code:'IT411',name:'Capstone and Research 2'}];
  api.requestJson.mockImplementation(async(url,options)=>{
    calls.push([url,options?.body]);
    if(url==='/academic/sections/5/term'){const body=JSON.parse(options.body);if(!body.preview)assigned=true;
      return {term:body.term,sections:[{id:5,name:'GO1',subject:'IT411'},{id:6,name:'G02',subject:'IT411'}],groups:[{id:1,code:'GRP-001'}],warnings:['IT411 GO1: requires on-semester sections such as G1/G2.']};}
    return {subjects,sections:[{id:5,name:'GO1',subjectId:1,term:assigned?'2026-2027 / 1':null,students:3}],groups:[],deliverables:[]};
  });
  const container=document.createElement('div');document.body.appendChild(container);const root=createRoot(container);
  const button=text=>[...container.querySelectorAll('button')].find(b=>b.textContent.startsWith(text));
  try{
    await act(async()=>root.render(<MemoryRouter future={{v7_startTransition:true,v7_relativeSplatPath:true}}><AcademicSetup/></MemoryRouter>));
    const panel=()=>container.querySelector('.resolve-terms');
    expect(panel().textContent).toContain('GO1');expect(panel().textContent).toContain('IT411');
    await act(async()=>Simulate.click(button('Assign to')));
    expect(JSON.parse(calls.find(c=>c[0]==='/academic/sections/5/term')[1]).preview).toBe(true);
    expect(panel().textContent).toContain('IT411 GO1, IT411 G02');expect(panel().textContent).toContain('GRP-001');expect(panel().textContent).toContain('naming convention');
    expect(assigned).toBe(false);
    await act(async()=>Simulate.click(button('Confirm and assign')));
    expect(assigned).toBe(true);
    expect(container.textContent).toContain('to 2 sections and 1 group');
  }finally{act(()=>root.unmount());container.remove();}
});
