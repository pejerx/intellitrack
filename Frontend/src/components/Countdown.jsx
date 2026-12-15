import {useEffect,useState} from 'react';

const parse=value=>new Date(/[zZ]|[+-]\d{2}:\d{2}$/.test(value)?value:value+'+08:00').getTime();
const unit=(n,word)=>`${n} ${word}${n===1?'':'s'}`;
const span=ms=>{
  const minutes=Math.floor(ms/60000),hours=Math.floor(minutes/60),days=Math.floor(hours/24);
  if(days>0)return hours%24?`${unit(days,'day')} ${unit(hours%24,'hour')}`:unit(days,'day');
  if(hours>0)return minutes%60?`${unit(hours,'hour')} ${unit(minutes%60,'minute')}`:unit(hours,'hour');
  return minutes>0?unit(minutes,'minute'):'less than a minute';
};
/** Remaining time before a deadline (Asia/Manila when no offset is given). Null when nothing is due. */
export const timeLeft=(dueAt,submitted,now=Date.now())=>{
  if(!dueAt||submitted)return null;
  const diff=parse(dueAt)-now;
  return diff>=0?`${span(diff)} left`:`Overdue by ${span(-diff)}`;
};

export default function Countdown({dueAt,submitted}){
  const [now,setNow]=useState(Date.now);
  useEffect(()=>{if(!dueAt||submitted)return undefined;const id=setInterval(()=>setNow(Date.now()),60000);return ()=>clearInterval(id);},[dueAt,submitted]);
  const text=timeLeft(dueAt,submitted,now);
  return text?<span className={`deadline-countdown${text.startsWith('Overdue')?' is-overdue':''}`} role="timer">{text}</span>:null;
}
