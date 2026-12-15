import { useState, useEffect, useCallback } from "react";
import {
  Users,
  Plus,
  Edit,
  Trash2,
  CheckCircle2,
  UserMinus,
  Search,
  X,
  ChevronRight,
} from "lucide-react";
import apiService from "../../services/ApiService";
import {Link} from 'react-router-dom';
import '../../styles/Tracking.css';
import AcademicTermFields,{initialTerm} from '../../components/AcademicTermFields';

const CoordinatorGroupManagement = () => {
  const [groups, setGroups] = useState([]);
  const [search, setSearch] = useState('');
  const [termFilter, setTermFilter] = useState('');
  const terms = [...new Set(groups.map(g=>g.academicTerm).filter(Boolean))].sort().reverse();
  const visibleGroups = groups.filter(g=>(!termFilter||g.academicTerm===termFilter)&&[g.code,g.title,g.subjectCode,...(g.students||[]).map(s=>s.fullName)].some(value=>(value||'').toLowerCase().includes(search.trim().toLowerCase())));
  const [users, setUsers] = useState([]);
  const [subjects, setSubjects] = useState([]);
  const [enrollments, setEnrollments] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);
  const [success, setSuccess] = useState(null);
  const [showGroupModal, setShowGroupModal] = useState(false);
  const [showAssignModal, setShowAssignModal] = useState(false);
  const [editingId, setEditingId] = useState(null);
  const [selectedGroup, setSelectedGroup] = useState(null);
  const [newGroup, setNewGroup] = useState({
    code: "",
    title: "",
    adviserId: "",
    subjectCode: "", academicTerm: initialTerm(),
  });
  const [assignSearch, setAssignSearch] = useState("");
  const [assignSectionFilter, setAssignSectionFilter] = useState("");
  const [selectedEnrollmentIds, setSelectedEnrollmentIds] = useState([]);
  const [confirmDialog, setConfirmDialog] = useState(null); // { message, onConfirm }
  const [deleteReview, setDeleteReview] = useState(null);
  const [deleteSaving, setDeleteSaving] = useState(false);

  // After an edit, refresh in place (silent) so open dialogs, filters and scroll position stay put.
  const fetchData = useCallback(async (silent = false) => {
    try {
      if (!silent) setLoading(true);
      setError(null);
      const [groupsData, usersData, enrollmentsData, subjectsRes] = await Promise.all([
        apiService.getGroups(),
        apiService.getAllUsers(),
        apiService.getAllStudentEnrollments(),
        apiService.requestJson("/subjects"),
      ]);
      setGroups(Array.isArray(groupsData) ? groupsData.filter(g=>!g.semesterArchived) : []);
      setUsers(Array.isArray(usersData) ? usersData : []);
      setEnrollments(Array.isArray(enrollmentsData) ? enrollmentsData : []);
      const subjectsData = subjectsRes?.data ?? subjectsRes;
      setSubjects(Array.isArray(subjectsData) ? subjectsData : []);
    } catch (err) {
      console.error("Failed to fetch data", err);
      setError("Failed to load data.");
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    fetchData();
  }, [fetchData]);

  const advisers = users.filter((u) => u.role === "adviser");

  const getAssignedEnrollmentIds = (group) => {
    if (!group || !group.students) return [];
    return group.students.map((s) => s.id);
  };

  const getStudentGroupInfo = (enrollmentId) => {
    for (const group of groups) {
      if (group.students?.some((s) => s.id === enrollmentId)) {
        return group;
      }
    }
    return null;
  };

  const availableSections = [
    ...new Set(enrollments.map((e) => e.sectionName).filter(Boolean)),
  ];

  // Determine the subject code already established in the selected group
  const groupSubjectCode = selectedGroup?.students?.[0]?.subjectCode || null;

  const filteredAvailableEnrollments = enrollments.filter((e) => {
    const matchesSearch =
      !assignSearch ||
      e.fullName?.toLowerCase().includes(assignSearch.toLowerCase()) ||
      e.studentId?.toLowerCase().includes(assignSearch.toLowerCase()) ||
      e.subjectName?.toLowerCase().includes(assignSearch.toLowerCase());
    const matchesSection =
      !assignSectionFilter || e.sectionName === assignSectionFilter;
    const notAssignedToCurrent = selectedGroup
      ? !getAssignedEnrollmentIds(selectedGroup).includes(e.id)
      : true;
    return matchesSearch && matchesSection && notAssignedToCurrent && !!selectedGroup?.academicTerm && e.academicTerm === selectedGroup.academicTerm && !!selectedGroup.subjectCode && e.subjectCode === selectedGroup.subjectCode;
  });

  // Explains an empty member list and points to the screen that fixes it.
  const emptyReason = (() => {
    if (!selectedGroup) return null;
    if (!selectedGroup.subjectCode || !selectedGroup.academicTerm)
      return { text: "This group has no subject or academic term yet. Close this window, use Edit to set them, then add members." };
    if (assignSearch || assignSectionFilter) return { text: "No students match your search or section filter." };
    const sameSubject = enrollments.filter((e) => e.subjectCode === selectedGroup.subjectCode);
    const inTerm = sameSubject.filter((e) => e.academicTerm === selectedGroup.academicTerm).length;
    const noTerm = sameSubject.filter((e) => !e.academicTerm).length;
    if (inTerm) return { text: `All ${selectedGroup.subjectCode} students in ${selectedGroup.academicTerm} are already in this group.` };
    if (noTerm) return {
      text: `No ${selectedGroup.subjectCode} students are enrolled in ${selectedGroup.academicTerm} yet. ${noTerm} ${selectedGroup.subjectCode} student${noTerm === 1 ? " is" : "s are"} in sections without an academic term; assign the term to those sections first.`,
      link: { to: "/coordinator/setup?tab=subjects", label: "Assign section terms in Academic setup" },
    };
    return {
      text: `No ${selectedGroup.subjectCode} students are enrolled in ${selectedGroup.academicTerm}. Import a classlist or add students to a section first.`,
      link: { to: "/coordinator/classlist-view", label: "Open Students & sections" },
    };
  })();

  const [adviserSaving, setAdviserSaving] = useState(null);
  const handleAssignAdviser = async (group, adviserId) => {
    const adviser = advisers.find((a) => String(a.id) === String(adviserId));
    setAdviserSaving(group.id);
    setError(null);
    setSuccess(null);
    try {
      await apiService.assignAdviserToGroup(group.id, Number(adviserId));
      setSuccess(`${adviser ? `${adviser.firstName} ${adviser.lastName}` : "The adviser"} now advises ${group.code}. The adviser and the group's students were notified.`);
      await fetchData(true);
    } catch (err) {
      setError(err.message || "Failed to assign adviser.");
    } finally {
      setAdviserSaving(null);
    }
  };

  const handleCreateOrUpdateGroup = async () => {
    if (!newGroup.code || !newGroup.title) {
      setError("Please fill in all required fields");
      return;
    }

    try {
      setError(null);
      setSuccess(null);
      if (editingId) {
        await apiService.updateGroup(editingId, {
          code: newGroup.code,
          title: newGroup.title,
          subjectCode: newGroup.subjectCode || undefined, academicTerm: newGroup.academicTerm,
        });
        if (newGroup.adviserId) {
          await apiService.assignAdviserToGroup(
            editingId,
            Number(newGroup.adviserId),
          );
        }
        setSuccess("Group updated successfully!");
      } else {
        const createdGroup = await apiService.createGroup({
          code: newGroup.code,
          title: newGroup.title,
          subjectCode: newGroup.subjectCode || undefined, academicTerm: newGroup.academicTerm,
        });
        if (createdGroup && createdGroup.id && newGroup.adviserId) {
          await apiService.assignAdviserToGroup(
            createdGroup.id,
            Number(newGroup.adviserId),
          );
        }
        setSuccess("Group created successfully!");
      }
      await fetchData(true);
      setShowGroupModal(false);
      setNewGroup({ code: "", title: "", adviserId: "", subjectCode: "", academicTerm: initialTerm() });
      setEditingId(null);
    } catch (err) {
      console.error("Failed to save group", err);
      setError(err.message || "Failed to save group.");
    }
  };

  const handleEditGroup = (group) => {
    setEditingId(group.id);
    setNewGroup({
      code: group.code,
      title: group.title,
      adviserId: group.adviser?.id ? String(group.adviser.id) : "",
      subjectCode: group.subjectCode || "", academicTerm: group.academicTerm || initialTerm(),
    });
    setShowGroupModal(true);
  };

  const handleDeleteGroup = async (groupId) => {
    try {
      setError(null);
      setDeleteReview(await apiService.getGroupDeletionReview(groupId));
    } catch (err) {
      setError(err.message || "Could not load the group deletion review.");
    }
  };

  const confirmReviewedDelete = async () => {
    if (!deleteReview) return;
    setDeleteSaving(true);
    try {
      setError(null);
      await apiService.confirmDeleteGroup(deleteReview.id, deleteReview.reviewVersion);
      setDeleteReview(null);
      setSuccess(`Group ${deleteReview.code} and its reviewed history were deleted.`);
      await fetchData(true);
    } catch (err) {
      setError(err.message || "Failed to delete group.");
      setDeleteReview(null);
    } finally {
      setDeleteSaving(false);
    }
  };

  const handleOpenAssignModal = (group) => {
    setSelectedGroup(group);
    setSelectedEnrollmentIds([]);
    setAssignSearch("");
    setAssignSectionFilter("");
    setShowAssignModal(true);
  };

  const handleAddStudent = (enrollment) => {
    // Block students from a different class code
    if (groupSubjectCode && enrollment.subjectCode !== groupSubjectCode) {
      setError(
        `Cannot add ${enrollment.fullName}: they are enrolled in ${enrollment.subjectCode || "a different subject"}, but this group requires ${groupSubjectCode}.`,
      );
      return; // grayed out — do nothing
    }
    // Students already in another group are moved here when the assignments are saved.
    if (!selectedEnrollmentIds.includes(enrollment.id)) {
      setSelectedEnrollmentIds([...selectedEnrollmentIds, enrollment.id]);
    }
  };

  const handleRemoveStudent = (enrollmentId) => {
    setSelectedEnrollmentIds(
      selectedEnrollmentIds.filter((id) => id !== enrollmentId),
    );
  };

  const handleRemoveEnrollmentFromGroup = async (enrollmentId) => {
    setConfirmDialog({
      message: "Remove this student from the group? Their enrollment and submissions will be preserved.",
      onConfirm: async () => {
        try {
          setError(null);
          setSuccess(null);
          await apiService.removeStudentsFromGroup(selectedGroup.id, [
            enrollmentId,
          ]);
          // Immediately update local state so the UI reflects the change without waiting for refetch
          setSelectedGroup((prev) => ({
            ...prev,
            students: prev.students.filter((s) => s.id !== enrollmentId),
          }));
          setSuccess("Student removed successfully!");
          fetchData(true); // background refresh
        } catch (err) {
          console.error("Failed to remove student", err);
          setError(err.message || "Failed to remove student.");
        }
      },
    });
  };

  const handleSaveAssignments = async () => {
    try {
      setError(null);
      setSuccess(null);
      if (selectedEnrollmentIds.length > 0) {
        const moved = selectedEnrollmentIds.filter((id) => getStudentGroupInfo(id)).length;
        const added = selectedEnrollmentIds.length - moved;
        await apiService.moveStudentsToGroup(
          selectedGroup.id,
          selectedEnrollmentIds,
        );
        setSuccess(
          [added && `${added} student${added === 1 ? "" : "s"} added`, moved && `${moved} moved from another group`]
            .filter(Boolean).join(", ") + ` — ${selectedGroup.code} updated.`,
        );
        await fetchData(true);
      }
      setShowAssignModal(false);
      setSelectedGroup(null);
      setSelectedEnrollmentIds([]);
    } catch (err) {
      console.error("Failed to assign students", err);
      setError(err.message || "Failed to assign students.");
    }
  };

  if (loading)
    return (
      <div
        className="fade-in"
        style={{
          display: "flex",
          justifyContent: "center",
          alignItems: "center",
          minHeight: "400px",
          fontSize: "1.125rem",
          color: "#6b7280",
        }}
      >
        Loading group data...
      </div>
    );

  return (
    <div className="fade-in coordinator-management">
      <div className="page-header">
        <h1 className="page-title">Groups & advisers</h1>
        <p className="page-description">
          Create, edit, and manage student groups and adviser assignments.
        </p>
      </div>


      {error && (
        <div
          style={{
            marginBottom: "1rem",
            padding: "0.75rem 1rem",
            backgroundColor: "#fef2f2",
            border: "1px solid #fecaca",
            borderRadius: "0.375rem",
            color: "#b91c1c",
            display: "flex",
            alignItems: "center",
            gap: "0.5rem",
          }}
        >
          <X size={18} />
          {error}
        </div>
      )}

      {success && (
        <div
          style={{
            marginBottom: "1rem",
            padding: "0.75rem 1rem",
            backgroundColor: "#f0fdf4",
            border: "1px solid #bbf7d0",
            borderRadius: "0.375rem",
            color: "#166534",
            display: "flex",
            alignItems: "center",
            gap: "0.5rem",
          }}
        >
          <CheckCircle2 size={18} />
          {success}
        </div>
      )}

      <div className="tracking-filters management-toolbar">
        <label>Find a group<input type="search" value={search} onChange={e=>setSearch(e.target.value)} placeholder="Group, subject or student" /></label>
        <label>Academic term<select value={termFilter} onChange={e=>setTermFilter(e.target.value)}><option value="">All active terms</option>{terms.map(t=><option key={t}>{t}</option>)}</select></label>
        <Link className="btn btn-secondary" to="/coordinator/setup?tab=semesters">Semester history</Link>
      </div>
      <div className="card">
        <div className="card-header">
          <h2 className="card-title">Groups ({visibleGroups.length})</h2>
          <button
            className="btn btn-primary"
            onClick={() => {
              setEditingId(null);
              setNewGroup({ code: "", title: "", adviserId: "", subjectCode: "", academicTerm: initialTerm() });
              setShowGroupModal(true);
            }}
          >
            <Plus size={16} /> New Group
          </button>
        </div>
        <div className="table-container">
          <table className="data-table">
            <thead>
              <tr>
                <th style={{ width: "12%" }}>Identifier</th>
                <th style={{ width: "25%" }}>Group Code</th>
                <th style={{ width: "20%" }}>Adviser</th>
                <th style={{ width: "28%" }}>Members</th>
                <th style={{ width: "15%" }}>Actions</th>
              </tr>
            </thead>
            <tbody>
              {visibleGroups.map((group) => (
                <tr key={group.id}>
                  <td style={{ fontWeight: 600, color: "#1f2937" }}>
                    {group.code}
                  </td>
                  <td>{group.title}<span className="scope-note">{group.subjectCode||'Subject not assigned'} · {group.academicTerm||'Term not assigned'}</span>{(!group.subjectCode||!group.academicTerm)&&<span className="scope-note">Incomplete setup: use Edit to set the subject and term before adding members.</span>}</td>
                  <td>
                    {/* Change the adviser right here; students see their adviser through the group. */}
                    <select
                      className="form-select"
                      aria-label={`Adviser for ${group.code}`}
                      value={group.adviser?.id ? String(group.adviser.id) : ""}
                      disabled={adviserSaving === group.id}
                      onChange={(e) => e.target.value && handleAssignAdviser(group, e.target.value)}
                    >
                      {!group.adviser && <option value="">Unassigned: choose…</option>}
                      {advisers.map((a) => (
                        <option key={a.id} value={String(a.id)}>{a.firstName} {a.lastName}</option>
                      ))}
                    </select>
                  </td>
                  <td>
                    <div
                      style={{
                        display: "flex",
                        flexWrap: "wrap",
                        gap: "0.5rem",
                      }}
                    >
                      {group.students?.map((student) => (
                        <span
                          key={student.id}
                          style={{
                            display: "inline-flex",
                            alignItems: "center",
                            gap: "0.375rem",
                            padding: "0.25rem 0.75rem",
                            backgroundColor: "#e0f2fe",
                            color: "#0369a1",
                            borderRadius: "9999px",
                            fontSize: "0.875rem",
                          }}
                        >
                          {student.fullName}
                        </span>
                      ))}
                      {(!group.students || group.students.length === 0) && (
                        <span
                          style={{ color: "#9ca3af", fontSize: "0.875rem" }}
                        >
                          No members
                        </span>
                      )}
                    </div>
                  </td>
                  <td>
                    <div style={{ display: "flex", gap: "0.5rem" }}>
                      <button
                        className="btn btn-secondary btn-sm"
                        onClick={() => handleOpenAssignModal(group)}
                        title="Assign Students"
                      >
                        <Users size={14} /> Members
                      </button>
                      <button
                        className="btn btn-secondary btn-sm"
                        onClick={() => handleEditGroup(group)}
                        title="Edit Group"
                      >
                        <Edit size={14} /> Edit
                      </button>
                      <button
                        className="btn btn-danger btn-sm"
                        onClick={() => handleDeleteGroup(group.id)}
                        title="Delete Group" aria-label={`Delete ${group.title}`}
                      >
                        <Trash2 size={14} />
                      </button>
                    </div>
                  </td>
                </tr>
              ))}
              {visibleGroups.length === 0 && (
                <tr>
                  <td
                    colSpan="5"
                    style={{
                      textAlign: "center",
                      padding: "3rem",
                      color: "#6b7280",
                    }}
                  >
                    <Users
                      size={48}
                      style={{ margin: "0 auto 1rem", opacity: 0.3 }}
                    />
                    <div>{groups.length ? "No groups match your search." : "No active groups yet."}</div>
                    <div style={{ fontSize: "0.875rem", marginTop: "0.5rem" }}>
                      Import a classlist or create a group to get started.
                    </div>
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
      </div>

      {showGroupModal && (
        <div className="modal-overlay">
          <div className="modal" style={{ maxWidth: 500 }}>
            <div className="modal-header">
              <h2 className="modal-title">
                {editingId ? "Edit Group" : "Create New Group"}
              </h2>
              <button
                className="modal-close"
                onClick={() => {
                  setShowGroupModal(false);
                  setEditingId(null);
                  setNewGroup({ code: "", title: "", adviserId: "", subjectCode: "", academicTerm: initialTerm() });
                }}
              >
                <X size={20} />
              </button>
            </div>
            <div className="modal-body">
              <div className="form-group">
                <label className="form-label">Group Identifier</label>
                <input
                  type="text"
                  className="form-input"
                  value={newGroup.code}
                  onChange={(e) =>
                    setNewGroup({ ...newGroup, code: e.target.value })
                  }
                  placeholder="e.g., GRP-001"
                />
              </div>
              <div className="form-group">
                <label className="form-label">Group Code</label>
                <input
                  type="text"
                  className="form-input"
                  value={newGroup.title}
                  onChange={(e) =>
                    setNewGroup({ ...newGroup, title: e.target.value })
                  }
                  placeholder="e.g., GRP-ALPHA"
                />
              </div>
              <div className="form-group">
                <AcademicTermFields value={newGroup.academicTerm} disabled={!!editingId && !!groups.find(g=>g.id===editingId)?.academicTerm} onChange={value=>setNewGroup({...newGroup,academicTerm:value})}/>{!!editingId && !groups.find(g=>g.id===editingId)?.academicTerm && <p className="form-help">This group has no academic term yet. Choose one; its members' sections must already be in that term.</p>}<label className="form-label">Subject</label>
                <select
                  className="form-select"
                  value={newGroup.subjectCode}
                  onChange={(e) =>
                    setNewGroup({ ...newGroup, subjectCode: e.target.value })
                  }
                >
                  <option value="">Select a subject</option>
                  {subjects.map((s) => (
                    <option key={s.id} value={s.code}>
                      {s.code} – {s.name}
                    </option>
                  ))}
                </select>
              </div>
              <div className="form-group">
                <label className="form-label">Assign Adviser</label>
                <select
                  className="form-select"
                  value={newGroup.adviserId}
                  onChange={(e) =>
                    setNewGroup({ ...newGroup, adviserId: e.target.value })
                  }
                >
                  <option value="">Select an adviser</option>
                  {advisers.map((adviser) => (
                    <option key={adviser.id} value={String(adviser.id)}>
                      {adviser.firstName} {adviser.lastName}
                    </option>
                  ))}
                </select>
              </div>
            </div>
            <div className="modal-footer">
              <button
                className="btn btn-secondary"
                onClick={() => {
                  setShowGroupModal(false);
                  setEditingId(null);
                  setNewGroup({ code: "", title: "", adviserId: "", subjectCode: "", academicTerm: initialTerm() });
                }}
              >
                Cancel
              </button>
              <button
                className="btn btn-primary"
                onClick={handleCreateOrUpdateGroup}
              >
                <CheckCircle2 size={16} /> {editingId ? "Update" : "Create"}{" "}
                Group
              </button>
            </div>
          </div>
        </div>
      )}

      {showAssignModal && selectedGroup && (
        <div className="modal-overlay">
          <div className="modal" style={{ maxWidth: 900, width: "95%" }}>
            <div className="modal-header">
              <h2 className="modal-title">
                Assign Students - {selectedGroup.code}
              </h2>
              <button
                className="modal-close"
                onClick={() => {
                  setShowAssignModal(false);
                  setSelectedGroup(null);
                  setSelectedEnrollmentIds([]);
                }}
              >
                <X size={20} />
              </button>
            </div>
            <div className="modal-body" style={{ padding: "1.5rem" }}>
              {groupSubjectCode && (
                <div
                  style={{
                    marginBottom: "0.75rem",
                    padding: "0.5rem 0.875rem",
                    backgroundColor: "#eff6ff",
                    border: "1px solid #bfdbfe",
                    borderRadius: "0.375rem",
                    fontSize: "0.8125rem",
                    color: "#1e40af",
                  }}
                >
                  This group is restricted to{" "}
                  <strong>{groupSubjectCode}</strong> students. Students from
                  other class codes are grayed out and cannot be added.
                </div>
              )}
              <div
                style={{
                  display: "flex",
                  gap: "1rem",
                  marginBottom: "1rem",
                  flexWrap: "wrap",
                  alignItems: "center",
                }}
              >
                <div style={{ flex: 1, minWidth: "200px" }}>
                  <div style={{ position: "relative" }}>
                    <Search
                      size={16}
                      style={{
                        position: "absolute",
                        left: "0.75rem",
                        top: "50%",
                        transform: "translateY(-50%)",
                        color: "#9ca3af",
                      }}
                    />
                    <input
                      type="text"
                      placeholder="Search students..."
                      value={assignSearch}
                      onChange={(e) => setAssignSearch(e.target.value)}
                      style={{
                        width: "100%",
                        padding: "0.5rem 0.75rem 0.5rem 2.5rem",
                        border: "1px solid #d1d5db",
                        borderRadius: "0.375rem",
                        fontSize: "0.875rem",
                      }}
                    />
                  </div>
                </div>
                <select
                  value={assignSectionFilter}
                  onChange={(e) => setAssignSectionFilter(e.target.value)}
                  style={{
                    padding: "0.5rem 0.75rem",
                    border: "1px solid #d1d5db",
                    borderRadius: "0.375rem",
                    fontSize: "0.875rem",
                    minWidth: "150px",
                  }}
                >
                  <option value="">All Sections</option>
                  {availableSections.map((section) => (
                    <option key={section} value={section}>
                      {section}
                    </option>
                  ))}
                </select>
              </div>

              <div
                style={{
                  display: "grid",
                  gridTemplateColumns: "1fr 1fr",
                  gap: "1.5rem",
                }}
              >
                <div>
                  <h3
                    style={{
                      fontSize: "1rem",
                      fontWeight: 600,
                      marginBottom: "0.75rem",
                      color: "#374151",
                    }}
                  >
                    Available Students
                  </h3>
                  <div
                    style={{
                      border: "1px solid #e5e7eb",
                      borderRadius: "0.5rem",
                      maxHeight: "400px",
                      overflowY: "auto",
                      backgroundColor: "#f9fafb",
                    }}
                  >
                    {filteredAvailableEnrollments.length === 0 ? (
                      <div
                        style={{
                          padding: "2rem",
                          textAlign: "center",
                          color: "#9ca3af",
                          fontSize: "0.875rem",
                        }}
                      >
                        <p style={{ margin: 0 }}>{emptyReason?.text || "No available students found"}</p>
                        {emptyReason?.link && <p style={{ marginTop: "0.75rem" }}><Link to={emptyReason.link.to}>{emptyReason.link.label}</Link></p>}
                      </div>
                    ) : (
                      filteredAvailableEnrollments.map((enrollment) => {
                        const existingGroup = getStudentGroupInfo(
                          enrollment.id,
                        );
                        const isDifferentClass =
                          groupSubjectCode &&
                          enrollment.subjectCode !== groupSubjectCode;
                        return (
                          <div
                            key={enrollment.id}
                            style={{
                              display: "flex",
                              justifyContent: "space-between",
                              alignItems: "center",
                              padding: "0.75rem 1rem",
                              borderBottom: "1px solid #e5e7eb",
                              backgroundColor: isDifferentClass
                                ? "#f3f4f6"
                                : existingGroup
                                  ? "#fef3c7"
                                  : "white",
                              cursor: isDifferentClass
                                ? "not-allowed"
                                : "pointer",
                              opacity: isDifferentClass ? 0.5 : 1,
                              transition: "background-color 0.15s",
                            }}
                            onMouseEnter={(e) => {
                              if (!isDifferentClass)
                                e.currentTarget.style.backgroundColor =
                                  existingGroup ? "#fde68a" : "#f3f4f6";
                            }}
                            onMouseLeave={(e) => {
                              if (!isDifferentClass)
                                e.currentTarget.style.backgroundColor =
                                  existingGroup ? "#fef3c7" : "white";
                            }}
                            onClick={() => handleAddStudent(enrollment)}
                          >
                            <div style={{ flex: 1 }}>
                              <div
                                style={{
                                  fontWeight: 500,
                                  color: isDifferentClass
                                    ? "#9ca3af"
                                    : existingGroup
                                      ? "#92400e"
                                      : "#1f2937",
                                }}
                              >
                                {enrollment.fullName}
                              </div>
                              <div
                                style={{
                                  fontSize: "0.75rem",
                                  color: "#6b7280",
                                }}
                              >
                                {enrollment.studentId} •{" "}
                                {enrollment.subjectCode} •{" "}
                                {enrollment.sectionName}
                              </div>
                              {isDifferentClass && (
                                <div
                                  style={{
                                    fontSize: "0.7rem",
                                    color: "#ef4444",
                                    marginTop: "0.25rem",
                                  }}
                                >
                                  Different class code — cannot add to this
                                  group
                                </div>
                              )}
                              {!isDifferentClass && existingGroup && (
                                <div
                                  style={{
                                    fontSize: "0.7rem",
                                    color: "#b45309",
                                    marginTop: "0.25rem",
                                  }}
                                >
                                  In {existingGroup.code} — select to move here
                                </div>
                              )}
                            </div>
                            {!isDifferentClass && (
                              <ChevronRight
                                size={16}
                                style={{ color: "#9ca3af" }}
                              />
                            )}
                          </div>
                        );
                      })
                    )}
                  </div>
                </div>

                <div>
                  <h3
                    style={{
                      fontSize: "1rem",
                      fontWeight: 600,
                      marginBottom: "0.75rem",
                      color: "#374151",
                    }}
                  >
                    Assigned Students (
                    {getAssignedEnrollmentIds(selectedGroup).length +
                      selectedEnrollmentIds.length}
                    )
                  </h3>
                  <div
                    style={{
                      border: "1px solid #e5e7eb",
                      borderRadius: "0.5rem",
                      maxHeight: "400px",
                      overflowY: "auto",
                      backgroundColor: "#f9fafb",
                    }}
                  >
                    {selectedGroup.students?.map((student) => (
                      <div
                        key={student.id}
                        style={{
                          display: "flex",
                          justifyContent: "space-between",
                          alignItems: "center",
                          padding: "0.75rem 1rem",
                          borderBottom: "1px solid #e5e7eb",
                          backgroundColor: "#eff6ff",
                        }}
                      >
                        <div>
                          <div style={{ fontWeight: 500, color: "#1e40af" }}>
                            {student.fullName}
                          </div>
                          <div
                            style={{ fontSize: "0.75rem", color: "#6b7280" }}
                          >
                            {student.studentId} • {student.subjectCode} •{" "}
                            {student.sectionName}
                          </div>
                          <div
                            style={{
                              fontSize: "0.7rem",
                              color: student.userId ? "#166534" : "#92400e",
                              marginTop: "0.25rem",
                            }}
                          >
                            {student.userId
                              ? "✓ Linked to account"
                              : "⚠ Not linked"}
                          </div>
                        </div>
                        <button
                          onClick={() =>
                            handleRemoveEnrollmentFromGroup(student.id)
                          }
                          style={{
                            padding: "0.25rem 0.5rem",
                            border: "none",
                            backgroundColor: "transparent",
                            color: "#dc2626",
                            cursor: "pointer",
                            borderRadius: "0.25rem",
                          }}
                          title="Remove"
                        >
                          <UserMinus size={16} />
                        </button>
                      </div>
                    ))}
                    {selectedEnrollmentIds.map((enrollmentId) => {
                      const enrollment = enrollments.find(
                        (e) => e.id === enrollmentId,
                      );
                      if (!enrollment) return null;
                      return (
                        <div
                          key={`new-${enrollmentId}`}
                          style={{
                            display: "flex",
                            justifyContent: "space-between",
                            alignItems: "center",
                            padding: "0.75rem 1rem",
                            borderBottom: "1px solid #e5e7eb",
                            backgroundColor: "#dcfce7",
                          }}
                        >
                          <div>
                            <div style={{ fontWeight: 500, color: "#166534" }}>
                              {enrollment.fullName}
                            </div>
                            <div
                              style={{ fontSize: "0.75rem", color: "#6b7280" }}
                            >
                              {enrollment.studentId} • {enrollment.subjectCode}{" "}
                              • {enrollment.sectionName}
                            </div>
                            {getStudentGroupInfo(enrollmentId) && (
                              <div style={{ fontSize: "0.7rem", color: "#b45309", marginTop: "0.25rem" }}>
                                Will be moved from {getStudentGroupInfo(enrollmentId).code}
                              </div>
                            )}
                          </div>
                          <button
                            onClick={() => handleRemoveStudent(enrollmentId)}
                            style={{
                              padding: "0.25rem 0.5rem",
                              border: "none",
                              backgroundColor: "transparent",
                              color: "#dc2626",
                              cursor: "pointer",
                              borderRadius: "0.25rem",
                            }}
                            title="Remove"
                          >
                            <X size={16} />
                          </button>
                        </div>
                      );
                    })}
                    {getAssignedEnrollmentIds(selectedGroup).length === 0 &&
                      selectedEnrollmentIds.length === 0 && (
                        <div
                          style={{
                            padding: "2rem",
                            textAlign: "center",
                            color: "#9ca3af",
                            fontSize: "0.875rem",
                          }}
                        >
                          No students assigned yet
                        </div>
                      )}
                  </div>
                </div>
              </div>
            </div>
            <div className="modal-footer">
              <button
                className="btn btn-secondary"
                onClick={() => {
                  setShowAssignModal(false);
                  setSelectedGroup(null);
                  setSelectedEnrollmentIds([]);
                }}
              >
                Cancel
              </button>
              <button
                className="btn btn-primary"
                onClick={handleSaveAssignments}
                disabled={selectedEnrollmentIds.length === 0}
                title={selectedEnrollmentIds.length === 0 ? "Select students on the left first" : undefined}
              >
                <CheckCircle2 size={16} /> Save Assignments
                {selectedEnrollmentIds.length > 0 && ` (${selectedEnrollmentIds.length})`}
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Custom Confirm Dialog */}
      {deleteReview && (
        <div className="modal-overlay" role="presentation">
          <section className="modal" role="dialog" aria-modal="true" aria-labelledby="delete-group-title" style={{ width: "min(620px, 94vw)", maxHeight: "85vh", overflow: "auto" }}>
            <h2 id="delete-group-title">Review group deletion</h2>
            <p><strong>{deleteReview.title} ({deleteReview.code})</strong><br />{deleteReview.subjectCode} · {deleteReview.academicTerm}</p>
            <p>This permanently deletes the group and its linked history. Student enrollments and accounts remain.</p>
            <ul>
              <li>{deleteReview.members.length} current members: {deleteReview.members.join(", ") || "none"}</li>
              <li>{deleteReview.submissionCount} submissions, {deleteReview.versionCount} versions, {deleteReview.commentCount} comments, and {deleteReview.feedbackCount} adviser evaluations</li>
              <li>{deleteReview.participationCount} individual contribution records</li>
              <li>{deleteReview.reminderCount} reminder logs and {deleteReview.riskLogCount} risk logs</li>
              <li>{deleteReview.pendingEmailCount} pending group emails will be cancelled</li>
              {(deleteReview.previousGroupId || deleteReview.successorCount > 0) && <li>Carry-forward links will be cleared; {deleteReview.successorCount} later group(s) remain.</li>}
            </ul>
            <p>Previously exported Google Sheets are separate copies and will not be changed.</p>
            <p className="form-help">This cannot be undone. Reopen the review if group data changes before confirmation.</p>
            <div className="modal-footer">
              <button className="btn btn-secondary" onClick={() => setDeleteReview(null)} disabled={deleteSaving}>Cancel</button>
              <button className="btn btn-danger" onClick={confirmReviewedDelete} disabled={deleteSaving}>{deleteSaving ? "Deleting…" : "Delete group and history"}</button>
            </div>
          </section>
        </div>
      )}

      {confirmDialog && (
        <div
          style={{
            position: "fixed",
            inset: 0,
            backgroundColor: "rgba(0,0,0,0.5)",
            display: "flex",
            alignItems: "center",
            justifyContent: "center",
            zIndex: 2000,
          }}
        >
          <div
            style={{
              background: "#fff",
              borderRadius: "0.75rem",
              padding: "1.5rem",
              maxWidth: 420,
              width: "90%",
              boxShadow: "0 20px 60px rgba(0,0,0,0.2)",
            }}
          >
            <h3
              style={{
                margin: "0 0 0.75rem 0",
                fontSize: "1.1rem",
                color: "#111827",
              }}
            >
              Confirm Action
            </h3>
            <p style={{ margin: "0 0 1.5rem 0", color: "#6b7280" }}>
              {confirmDialog.message}
            </p>
            <div
              style={{
                display: "flex",
                gap: "0.75rem",
                justifyContent: "flex-end",
              }}
            >
              <button
                className="btn btn-secondary"
                onClick={() => setConfirmDialog(null)}
              >
                Cancel
              </button>
              <button
                className="btn btn-danger"
                style={{
                  backgroundColor: "#dc2626",
                  color: "#fff",
                  border: "none",
                }}
                onClick={() => {
                  confirmDialog.onConfirm();
                  setConfirmDialog(null);
                }}
              >
                Confirm
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};

export default CoordinatorGroupManagement;
