import { memo, useMemo, useState } from 'react';
import { ChevronDown } from 'lucide-react';
import { buildGuideSections } from '../../config/navigation';
import './GuideNav.css';

const ICON_SIZE = 22;

function rowTitle(item) {
  return item.description ? `${item.label}: ${item.description}` : item.label;
}

function holdsKey(item, key) {
  return item.key === key || Boolean(item.children?.some((child) => child.key === key));
}

function GuideLink({ item, selectedKey, onNavigate }) {
  const Icon = item.icon;
  const active = item.key === selectedKey;
  return (
    <li>
      <button
        type="button"
        className={`guide-nav__row${active ? ' is-active' : ''}`}
        aria-current={active ? 'page' : undefined}
        title={rowTitle(item)}
        onClick={() => onNavigate?.(item.key)}
      >
        {Icon && <Icon size={ICON_SIZE} aria-hidden="true" />}
        <span className="guide-nav__label">{item.label}</span>
      </button>
    </li>
  );
}

/** A row that folds a list open beneath it, the list hanging from a thin tree line. */
function GuideFold({ icon: Icon, label, title, open, active, onToggle, treeId, section = false, children }) {
  return (
    <>
      <button
        type="button"
        className={`guide-nav__row guide-nav__row--fold${section ? ' guide-nav__row--section' : ''}${active ? ' is-active' : ''}`}
        aria-expanded={open}
        aria-controls={treeId}
        title={title}
        onClick={onToggle}
      >
        {Icon && <Icon size={ICON_SIZE} aria-hidden="true" />}
        <span className="guide-nav__label">{label}</span>
        <ChevronDown className="guide-nav__chevron" size={20} aria-hidden="true" />
      </button>
      <ul id={treeId} className="guide-nav__tree" hidden={!open}>
        {children}
      </ul>
    </>
  );
}

function MiniGuide({ sections, selectedKey, onNavigate, label }) {
  return (
    <nav className="guide-nav guide-nav--mini" aria-label={label}>
      {sections.map((section, index) => (
        <ul key={section.key} className={`guide-nav__mini-list${index > 0 ? ' guide-nav__mini-list--split' : ''}`}>
          {section.items.map((item) => {
            const Icon = item.icon;
            const active = holdsKey(item, selectedKey);
            // A page with sub-pages opens its first one, as its first row did when expanded.
            const target = item.children?.length ? item.children[0].key : item.key;
            return (
              <li key={item.key}>
                <button
                  type="button"
                  className={`guide-nav__mini${active ? ' is-active' : ''}`}
                  aria-label={item.label}
                  aria-current={active ? 'page' : undefined}
                  title={rowTitle(item)}
                  onClick={() => onNavigate?.(target)}
                >
                  {Icon && <Icon size={ICON_SIZE} aria-hidden="true" />}
                  <span aria-hidden="true">{item.shortLabel || item.label}</span>
                </button>
              </li>
            );
          })}
        </ul>
      ))}
    </nav>
  );
}

/**
 * The side guide, laid out like YouTube's: pages of the first group at the top, later
 * groups as sections that fold open, sub-pages hanging from a tree line, and a 72 px
 * mini guide of icons with short labels when collapsed.
 */
function GuideNav({
  navigation,
  selectedKey,
  onNavigate,
  mini = false,
  expandAll = false,
  idPrefix = 'guide',
  label = 'Menu chính',
}) {
  const sections = useMemo(() => buildGuideSections(navigation), [navigation]);
  const [openState, setOpenState] = useState({});
  // Starting or clearing a search drops manual folds, so every match is visible.
  const [lastExpandAll, setLastExpandAll] = useState(expandAll);
  if (lastExpandAll !== expandAll) {
    setLastExpandAll(expandAll);
    setOpenState({});
  }
  const toggle = (key, open) => setOpenState((state) => ({ ...state, [key]: !open }));

  if (mini) {
    return <MiniGuide sections={sections} selectedKey={selectedKey} onNavigate={onNavigate} label={label} />;
  }

  const renderItems = (items) => items.map((item) => {
    if (!item.children?.length) {
      return <GuideLink key={item.key} item={item} selectedKey={selectedKey} onNavigate={onNavigate} />;
    }
    const holdsSelection = holdsKey(item, selectedKey);
    const open = openState[item.key] ?? (expandAll || holdsSelection);
    return (
      <li key={item.key}>
        <GuideFold
          icon={item.icon}
          label={item.label}
          title={rowTitle(item)}
          open={open}
          active={holdsSelection && !open}
          onToggle={() => toggle(item.key, open)}
          treeId={`${idPrefix}-${item.key}`}
        >
          {item.children.map((child) => (
            <GuideLink key={child.key} item={child} selectedKey={selectedKey} onNavigate={onNavigate} />
          ))}
        </GuideFold>
      </li>
    );
  });

  return (
    <nav className="guide-nav" aria-label={label}>
      {sections.map((section) => {
        if (section.top) {
          return (
            <ul key={section.key} className="guide-nav__list">
              {renderItems(section.items)}
            </ul>
          );
        }
        const open = openState[section.key] ?? true;
        return (
          <div key={section.key} className="guide-nav__section">
            <GuideFold
              icon={section.icon}
              label={section.label}
              title={section.label}
              open={open}
              active={!open && section.items.some((item) => holdsKey(item, selectedKey))}
              onToggle={() => toggle(section.key, open)}
              treeId={`${idPrefix}-${section.key}`}
              section
            >
              {renderItems(section.items)}
            </GuideFold>
          </div>
        );
      })}
    </nav>
  );
}

export default memo(GuideNav);
