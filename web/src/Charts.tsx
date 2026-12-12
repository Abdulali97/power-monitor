import {useEffect,useRef} from 'react'
import * as ec from 'echarts/core'
import {LineChart} from 'echarts/charts'
import {TooltipComponent,GridComponent} from 'echarts/components'
import {CanvasRenderer} from 'echarts/renderers'
import {time, type Point,type Metric} from './api'
ec.use([LineChart,TooltipComponent,GridComponent,CanvasRenderer])

export const metrics: Record<Metric,[string,string,string]>={
  inputV:['Input voltage','V','#6EA8FF'],outputV:['Output voltage','V','#55DCA0'],
  outputA:['Output current','A','#C39BFF'],loadPct:['Load','%','#68D8BD'],
  bankV:['Battery voltage','V','#72DDA8'],apparentVA:['Apparent power','VA','#A09BFF'],
  temperatureC:['Temperature','°C','#F6B86C']
}

export function Chart({rows,fields,mini=false,light=false}:{rows:Point[];fields:Metric[];mini?:boolean;light?:boolean}){
  const el=useRef<HTMLDivElement>(null)
  const graph=useRef<ec.ECharts|null>(null)
  useEffect(()=>{
    const node=el.current!
    const widget=ec.init(node)
    graph.current=widget
    const observer=new ResizeObserver(()=>widget.resize())
    observer.observe(node)
    return ()=>{observer.disconnect();widget.dispose()}
  },[])
  useEffect(()=>{
    const fg=light?'#5b6978':'#92a0b1'
    const gap=Math.max(35000,((rows.at(-1)?.ts??0)-(rows[0]?.ts??0))/50)
    const series=fields.map(field=>{
      const [name,unit,color]=metrics[field]
      const data: Array<[number,number|null]>=[]
      rows.forEach((p,i)=>{
        if(i>0 && p.ts-rows[i-1].ts>gap) data.push([p.ts-1,null])
        data.push([p.ts,p[field]])
      })
      return {name,type:'line',data,symbol:'circle',showSymbol:rows.length<4,symbolSize:4,
        smooth:false,itemStyle:{color},lineStyle:{color,width:mini?1.6:2.2},silent:mini,
        tooltip:{valueFormatter:(v:number|null)=>v==null?'—':v.toFixed(1)+' '+unit},
        areaStyle: mini||fields.length===1?{color:new ec.graphic.LinearGradient(0,0,0,1,[
          {offset:0,color:color+'49'},{offset:1,color:color+'01'}])}:undefined}
    })
    graph.current?.setOption({
      animation:false,grid:mini?{left:0,right:0,top:5,bottom:0}:{left:4,right:14,top:12,bottom:4,containLabel:true},
      tooltip:{show:!mini,trigger:'axis',confine:true,backgroundColor:light?'#fff':'#192229',borderColor:fg,textStyle:{color:fg}},
      xAxis:{type:'time',show:!mini,splitNumber:window.innerWidth<600?3:6,
        axisTick:{show:false},axisLine:{show:false},axisLabel:{color:fg,margin:14,hideOverlap:true,fontSize:11,
          formatter:(v:number)=>(rows.at(-1)?.ts??0)-(rows[0]?.ts??0)>86400000?new Date(v).toLocaleDateString('en-GB',{day:'numeric',month:'short'}):time(v).slice(0,5)}},
      yAxis:{type:'value',show:!mini,scale:true,splitNumber:4,minInterval:.1,
        splitLine:{lineStyle:{color:light?'#e4e9ee':'#29323b',type:'dashed'}},
        axisLabel:{color:fg,margin:12,fontSize:11,formatter:'{value} '+metrics[fields[0]][1]}},
      series
    },true)
  },[rows,fields.join(),light,mini])
  return <div ref={el} className={mini?'spark':'chart'} role="img" aria-label={fields.map(f=>metrics[f][0]).join(' and ')+' history'}/>
}
