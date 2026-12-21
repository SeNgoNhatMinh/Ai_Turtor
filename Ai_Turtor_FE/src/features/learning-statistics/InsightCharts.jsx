import {
  Bar, BarChart, CartesianGrid, Line, LineChart, ResponsiveContainer, Tooltip, XAxis, YAxis,
} from 'recharts';
import { useChartColors } from './chartColors';
import { formatNumber, longDate, shortDate } from './statisticsMath';

function ChartTooltip({ active, payload, label, grain, valueLabel, format }) {
  if (!active || !payload?.length) return null;
  const point = payload[0].payload;
  return (
    <div className="insight-tooltip">
      <strong>{grain === 'week' ? `Tuần từ ${longDate(label)}` : longDate(label)}</strong>
      <div>{valueLabel}: {format(payload[0].value, point)}</div>
    </div>
  );
}

/**
 * One measure over time: bars for counts, a line for a rate or a level. One axis only;
 * a second measure gets its own chart.
 */
export function TrendChart({
  points, dataKey, kind = 'bar', grain, valueLabel, ariaLabel, yDomain, format = (value) => formatNumber(value),
  height = 220, dots = false,
}) {
  const colors = useChartColors();
  const axisTick = { fill: colors.muted, fontSize: 12 };
  const common = { data: points, margin: { top: 8, right: 12, bottom: 0, left: 0 } };
  const axes = (
    <>
      <CartesianGrid vertical={false} stroke={colors.grid} />
      <XAxis
        dataKey="date"
        tickFormatter={shortDate}
        tick={axisTick}
        axisLine={{ stroke: colors.axis }}
        tickLine={false}
        minTickGap={18}
      />
      <YAxis
        tick={axisTick}
        axisLine={false}
        tickLine={false}
        width={44}
        allowDecimals={kind === 'line'}
        domain={yDomain}
        tickFormatter={(value) => formatNumber(value)}
      />
      <Tooltip
        cursor={kind === 'bar' ? { fill: colors.grid, opacity: 0.6 } : { stroke: colors.axis }}
        content={<ChartTooltip grain={grain} valueLabel={valueLabel} format={format} />}
      />
    </>
  );
  return (
    <div className="insight-chart" role="img" aria-label={ariaLabel}>
      <ResponsiveContainer width="100%" height={height}>
        {kind === 'bar' ? (
          <BarChart {...common} barCategoryGap={2}>
            {axes}
            <Bar dataKey={dataKey} fill={colors.series} radius={[4, 4, 0, 0]} maxBarSize={22} isAnimationActive={false} />
          </BarChart>
        ) : (
          <LineChart {...common}>
            {axes}
            <Line
              dataKey={dataKey}
              stroke={colors.series}
              strokeWidth={2}
              // Dots for sparse series, so a week between two empty weeks still shows.
              dot={dots ? { r: 4, fill: colors.series, stroke: colors.surface, strokeWidth: 2 } : false}
              activeDot={{ r: 4, stroke: colors.surface, strokeWidth: 2 }}
              connectNulls={false}
              isAnimationActive={false}
            />
          </LineChart>
        )}
      </ResponsiveContainer>
    </div>
  );
}

/**
 * Horizontal bars with the label and "n (x%)" written beside each bar, so the value never
 * depends on colour. items: [{ key, label, value, color, hint }]
 */
export function LabelledBars({ items, total, ariaLabel, emptyText = 'Chưa có dữ liệu.' }) {
  const colors = useChartColors();
  const sum = total ?? items.reduce((acc, item) => acc + (item.value || 0), 0);
  if (!sum) return <p className="insight-empty">{emptyText}</p>;
  const max = Math.max(...items.map((item) => item.value || 0), 1);
  return (
    <ul className="insight-bars" aria-label={ariaLabel}>
      {items.map((item) => {
        const share = sum ? Math.round(((item.value || 0) / sum) * 1000) / 10 : 0;
        return (
          <li key={item.key} title={item.hint || undefined}>
            <span className="insight-bars__label">{item.label}</span>
            <span className="insight-bars__track">
              <span
                className="insight-bars__fill"
                style={{ width: `${((item.value || 0) / max) * 100}%`, background: item.color || colors.series }}
              />
            </span>
            <span className="insight-bars__value">
              {formatNumber(item.value || 0)} <small>({formatNumber(share)}%)</small>
            </span>
          </li>
        );
      })}
    </ul>
  );
}
