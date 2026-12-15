import {useCallback,useEffect,useState} from 'react';
import {Link,useSearchParams} from 'react-router-dom';
import {useAuth} from '../context/AuthContext';
import api from '../services/ApiService';
import {dateTime} from './TrackingDashboard';
import AcademicTermFields,{initialTerm} from '../components/AcademicTermFields';
import '../styles/Tracking.css';
import SemesterHistory from '../components/SemesterHistory';
import '../styles/Coordinator.css';
const emptyForm=()=>({name:'',dueAt:'',reason:'',active:true});
const plural=(n,word)=>`${n} ${word}${n===1?'':'s'}`;
// Result of an action, shown next to the control that caused it.
function Feedback({state,area}){
  if(!state||state.area!==area)return null;
  return state.error?<p role="alert" className="tracking-error">{state.error}</p>:<p role="status" className="tracking-notice">{state.notice}</p>;
}
/** Legacy sections and groups without an academic term: preview what a term assignment changes, then confirm. */
function ResolveTerms({catalog,term,busy,semesterArchived,run,feedback}){
  const [preview,setPreview]=useState(null);
  const subjectCode=id=>catalog.subjects.find(s=>s.id===id)?.code||'Unknown subject';
  const sections=catalog.sections.filter(s=>!s.term);
  const groups=catalog.groups.filter(g=>!g.term);
  // Once everything has a term the panel goes away, but the result of the last assignment stays visible.
  if(!sections.length&&!groups.length)return <Feedback state={feedback} area="resolve"/>;
  const review=s=>run(async()=>setPreview({section:s,...await api.requestJson(`/academic/sections/${s.id}/term`,{method:'PUT',body:JSON.stringify({term,preview:true})})}),'','resolve',true);
  const confirm=()=>run(async()=>{await api.requestJson(`/academic/sections/${preview.section.id}/term`,{method:'PUT',body:JSON.stringify({term})});setPreview(null);},
    `Assigned ${term} to ${plural(preview.sections.length,'section')}${preview.groups.length?` and ${plural(preview.groups.length,'group')}`:''}. Their students now appear in group member lists, requirements and analytics for ${term}.`,'resolve');
  const assignGroup=g=>run(()=>api.requestJson(`/groups/${g.id}`,{method:'PUT',body:JSON.stringify({academicTerm:term})}),`Group ${g.code||g.name} assigned to ${term}.`,'resolve');
  return <section className="tracking-group resolve-terms" aria-labelledby="resolve-terms-title">
    <h2 id="resolve-terms-title">Sections and groups without an academic term</h2>
    <p>Students in these sections do not appear in group member lists, requirements or analytics. Choose the school year and semester at the top of this page, then assign. Sections that share a group are assigned together. <strong>A term cannot be changed after it is assigned.</strong></p>
    <Feedback state={feedback} area="resolve"/>
    {preview&&<div className="resolve-preview" role="dialog" aria-label="Confirm term assignment">
      <h3>Assign {preview.term}?</h3>
      <p>This assigns {preview.term} to:</p>
      <ul><li>Sections: {preview.sections.map(s=>`${s.subject} ${s.name}`).join(', ')}</li>{preview.groups.length>0&&<li>Groups: {preview.groups.map(g=>g.code||g.title).join(', ')}</li>}</ul>
      {preview.warnings.length>0&&<><p>These section names don't follow the naming convention for this semester. They are kept as they are; new imports must use the convention:</p><ul>{preview.warnings.map(w=><li key={w}>{w}</li>)}</ul></>}
      <div className="tracking-actions"><button className="btn btn-primary" disabled={busy} onClick={confirm}>Confirm and assign {preview.term}</button><button className="btn btn-secondary" disabled={busy} onClick={()=>setPreview(null)}>Cancel</button></div>
    </div>}
    {sections.length>0&&<div className="tracking-table"><table><thead><tr><th>Section</th><th>Subject</th><th>Students</th><th>Action</th></tr></thead><tbody>{sections.map(s=><tr key={s.id}><td>{s.name}</td><td>{subjectCode(s.subjectId)}</td><td>{s.students??'—'}</td><td><button className="btn btn-secondary" disabled={busy||semesterArchived||!!preview} onClick={()=>review(s)}>Assign to {term}…</button></td></tr>)}</tbody></table></div>}
    {groups.length>0&&<><h3>Groups without a term</h3><ul className="setup-list">{groups.map(g=><li key={g.id}><span>{g.code||g.name} · {g.name} · {g.subjectId?subjectCode(g.subjectId):'No subject'} · {plural(g.members||0,'member')}</span> {g.members>0?<small>Gets its term together with its members' sections above.</small>:<button className="btn btn-secondary" disabled={busy||semesterArchived} onClick={()=>assignGroup(g)}>Assign to {term}</button>}</li>)}</ul></>}
  </section>;
}
export default function AcademicSetup({requirementsOnly=false}){
  const {user}=useAuth();const coordinator=user?.role==='coordinator';
  const [params]=useSearchParams();const tab=requirementsOnly?'requirements':['subjects','requirements','semesters'].includes(params.get('tab'))?params.get('tab'):'subjects';
  const [catalog,setCatalog]=useState({subjects:[],sections:[],groups:[],deliverables:[]});
  const [term,setTerm]=useState(initialTerm),[subject,setSubject]=useState('');
  const [subjectForm,setSubjectForm]=useState({code:'',name:''});
  const [form,setForm]=useState(emptyForm),[section,setSection]=useState('');
  const [history,setHistory]=useState(null),[loading,setLoading]=useState(true);
  const [busy,setBusy]=useState(false),[feedback,setFeedback]=useState(null);
  const load=useCallback(async()=>setCatalog(await api.requestJson('/academic')),[]);
  useEffect(()=>{load().catch(e=>setFeedback({area:'top',error:e.message})).finally(()=>setLoading(false));},[load]);
  // area decides where the result is shown; quiet actions (previews) report only errors.
  const run=async(fn,message,area='top',quiet=false)=>{setBusy(true);setFeedback(null);try{await fn();if(!quiet){await load();setFeedback({area,notice:message});}}catch(e){setFeedback({area,error:e.message});}finally{setBusy(false);}};
  const save=e=>{e.preventDefault();run(async()=>{await api.requestJson('/academic/requirements',{method:'POST',body:JSON.stringify({...form,subjectId:Number(subject),term})});setForm(emptyForm());},'Requirement saved. Students see the updated deadline; connected calendars update automatically when automation is enabled.');};
  const edit=d=>{setSubject(String(d.subjectId||''));setTerm(d.term||term);setForm({...d,dueAt:d.dueAt?.slice(0,16)||'',reason:''});setHistory(null);window.scrollTo({top:0,behavior:'smooth'});};
  const requirements=catalog.deliverables.filter(d=>String(d.subjectId)===subject&&(!d.term||d.term===term));
  const sections=catalog.sections.filter(s=>String(s.subjectId)===subject&&s.term===term);
  const semesterArchived=(catalog.archivedTerms||[]).includes(term);
  const changeScope=()=>{setForm(emptyForm());setHistory(null);};
  return <div className="tracking-page"><header className="tracking-header"><div><h1>{requirementsOnly?'Requirements & deadlines':'Academic setup'}</h1><p>{requirementsOnly?'Assign work and manage its deadline in one place.':'Review subjects, sections and semester history.'}</p></div></header>
    <Feedback state={feedback} area="top"/>
    {!requirementsOnly&&<nav className="setup-tabs" aria-label="Academic setup pages">{[['subjects','Subjects & sections'],...(!coordinator?[['requirements','Requirements & deadlines']]:[]),['semesters','Semesters & history']].map(([id,label])=><Link key={id} to={`?tab=${id}`} aria-current={tab===id?'page':undefined}>{label}</Link>)}</nav>}
    {requirementsOnly&&<Link className="btn btn-secondary" to="/coordinator/calendar">View deadline calendar</Link>}
    {tab==='semesters'&&<SemesterHistory onChanged={load}/>}
    {tab!=='semesters'&&(loading?<p role="status">Loading academic setup...</p>:<>
    <fieldset className="tracking-filters" disabled={busy||!!form.id}><AcademicTermFields value={term} onChange={v=>{setTerm(v);changeScope();}}/><label>Subject<select value={subject} onChange={e=>{setSubject(e.target.value);changeScope();}}><option value="">Choose a subject</option>{catalog.subjects.map(s=><option key={s.id} value={s.id}>{s.code} — {s.name}</option>)}</select></label></fieldset>
    {semesterArchived&&<p className="tracking-notice">This semester is archived. View or reopen it in <Link to="?tab=semesters">Semesters &amp; history</Link>.</p>}
    {tab==='subjects'&&<>
    <section className="tracking-group"><h2>Subjects & sections</h2><p>Subjects and sections are created when you import a classlist.</p>
    {!catalog.subjects.length?<p>No subjects yet. {coordinator&&<Link to="/coordinator/classlist">Import your first classlist</Link>}</p>:<div className="tracking-table"><table><thead><tr><th>Subject</th><th>Sections in {term}</th></tr></thead><tbody>{catalog.subjects.filter(s=>!subject||String(s.id)===subject).map(s=><tr key={s.id}><td><strong>{s.code}</strong><small>{s.name}</small></td><td>{catalog.sections.filter(c=>c.subjectId===s.id&&c.term===term).map(c=>c.name).join(', ')||'No sections in this term'}</td></tr>)}</tbody></table></div>}</section>
    <details className="manual-setup"><summary>Add manually</summary><p>Use this only when a subject or section is missing from your import.</p><div className="setup-columns"><form className="tracking-form" onSubmit={e=>{e.preventDefault();run(async()=>{const result=await api.requestJson('/academic/subjects',{method:'POST',body:JSON.stringify(subjectForm)});setSubject(String(result.id));setSubjectForm({code:'',name:''});},`Subject ${subjectForm.code.trim().toUpperCase()} created and selected. Add its first section next; it then appears in Students & sections.`,'subject');}}><h2>Create a subject</h2><p>Create each subject once; reuse it in later school years. IT332 and IT411 always use their official names.</p><Feedback state={feedback} area="subject"/><label>Subject code<input required maxLength={255} placeholder="IT332" value={subjectForm.code} onChange={e=>setSubjectForm({...subjectForm,code:e.target.value})}/></label><label>Subject name<input required maxLength={255} placeholder="Capstone and Research 1" value={subjectForm.name} onChange={e=>setSubjectForm({...subjectForm,name:e.target.value})}/></label><button disabled={busy||semesterArchived} className="btn btn-primary">Create subject</button></form>
    <form className="tracking-form" onSubmit={e=>{e.preventDefault();run(async()=>{await api.requestJson('/academic/sections',{method:'POST',body:JSON.stringify({subjectId:Number(subject),section,term})});setSection('');},`Section ${section.trim()} created in ${term}. Add students to it in Students & sections, or import a classlist.`,'section');}}><h2>Create a section</h2><p>{subject?`For ${catalog.subjects.find(s=>String(s.id)===subject)?.code||'the selected subject'} in ${term}.`:'Create or choose a subject above to continue.'}</p><Feedback state={feedback} area="section"/><label>Section name<input required maxLength={255} value={section} onChange={e=>setSection(e.target.value)} placeholder="G01 (off-semester) or G1 (on-semester)"/></label><button className="btn btn-primary" disabled={busy||semesterArchived||!subject}>Create section</button><ul className="setup-list">{sections.map(s=><li key={s.id}>{s.name}</li>)}</ul>{subject&&!sections.length&&<p>No sections in this subject and term yet.</p>}</form></div></details>
    {<ResolveTerms catalog={catalog} term={term} busy={busy} semesterArchived={semesterArchived} run={run} feedback={feedback}/>}</>}
    {tab==='requirements'&&<>{!subject?<div className="tracking-empty">Choose a subject above. Subjects are created from the imported classlist.</div>:<><form className="tracking-form" onSubmit={save}><h2>{form.id?'Edit requirement / extend deadline':'Assign a requirement'}</h2><p>One deadline applies to every section of this subject and term. Times are Asia/Manila.</p><label>Requirement name<input required maxLength={255} value={form.name} onChange={e=>setForm({...form,name:e.target.value})}/></label><label>Deadline (Asia/Manila)<input required type="datetime-local" value={form.dueAt} onChange={e=>setForm({...form,dueAt:e.target.value})}/></label>{form.id&&<><label>Reason for deadline change or extension<input value={form.reason} onChange={e=>setForm({...form,reason:e.target.value})}/></label><label><span><input style={{width:'auto'}} type="checkbox" checked={form.active} onChange={e=>setForm({...form,active:e.target.checked})}/> Active requirement</span></label></>}<div className="tracking-actions"><button disabled={busy||semesterArchived} className="btn btn-primary">Save requirement</button>{form.id&&<button type="button" className="btn btn-secondary" onClick={()=>setForm(emptyForm())}>Cancel edit</button>}</div></form>
    <h2>Requirements for the selected subject and term</h2>{!requirements.length?<p className="tracking-empty">No requirements yet. Add the first one above.</p>:<div className="tracking-table"><table><thead><tr><th>Requirement</th><th>Term</th><th>Deadline</th><th>Actions</th></tr></thead><tbody>{requirements.map(d=><tr key={d.id}><td>{d.name}{!d.active?' (archived)':''}</td><td>{d.term||'Unassigned'}</td><td>{dateTime(d.dueAt)}</td><td><button disabled={busy||semesterArchived} className="btn btn-secondary" onClick={()=>edit(d)}>Edit</button> <button className="btn btn-secondary" disabled={busy||semesterArchived} onClick={()=>run(async()=>setHistory({name:d.name,rows:await api.requestJson(`/academic/requirements/${d.id}/history`)}),'History loaded.')}>History</button></td></tr>)}</tbody></table></div>}
    {history&&<section className="tracking-group"><h2>Deadline history: {history.name}</h2>{history.rows.length?<ul>{history.rows.map(log=><li key={log.id}>{dateTime(log.timestamp)} — {log.details}</li>)}</ul>:<p>No recorded changes yet.</p>}<button className="btn btn-secondary" onClick={()=>setHistory(null)}>Close history</button></section>}</>}</>}
    </>)}
  </div>;
}
