import React,{act} from 'react';
import {createRoot} from 'react-dom/client';
import Countdown,{timeLeft} from './Countdown';

let root,container;
beforeEach(()=>{global.IS_REACT_ACT_ENVIRONMENT=true;container=document.createElement('div');document.body.appendChild(container);root=createRoot(container);});
afterEach(()=>{act(()=>root.unmount());container.remove();});

const now=Date.parse('2026-12-15T10:00:00+08:00');
test('counts down to a Manila deadline and flags overdue work',()=>{
  expect(timeLeft('2026-12-18T12:30:00',false,now)).toBe('3 days 2 hours left');
  expect(timeLeft('2026-12-15T13:00:00',false,now)).toBe('3 hours left');
  expect(timeLeft('2026-12-15T10:45:00',false,now)).toBe('45 minutes left');
  expect(timeLeft('2026-12-15T10:00:30',false,now)).toBe('less than a minute left');
  expect(timeLeft('2026-12-14T09:00:00',false,now)).toBe('Overdue by 1 day 1 hour');
  // An explicit UTC offset is respected: 04:00Z is 12:00 in Manila.
  expect(timeLeft('2026-12-15T04:00:00Z',false,now)).toBe('2 hours left');
});
test('shows nothing once submitted or without a deadline',()=>{
  expect(timeLeft('2026-12-18T12:30:00',true,now)).toBeNull();
  expect(timeLeft(null,false,now)).toBeNull();
  act(()=>root.render(<Countdown dueAt="2026-12-18T12:30:00" submitted/>));
  expect(container.innerHTML).toBe('');
});
test('renders an overdue badge',()=>{
  act(()=>root.render(<Countdown dueAt="2000-01-01T00:00:00"/>));
  const badge=container.querySelector('[role="timer"]');
  expect(badge.textContent).toMatch(/^Overdue by/);
  expect(badge.classList.contains('is-overdue')).toBe(true);
});
