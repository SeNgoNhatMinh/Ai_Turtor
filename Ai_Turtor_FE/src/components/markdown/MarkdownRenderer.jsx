import { lazy, memo, Suspense, useMemo } from 'react';
import remarkGfm from 'remark-gfm';
import rehypeSlug from 'rehype-slug';
import { getNodeText, normalizeAiMarkdown, stripSourceSection } from '../../utils/markdownPreprocessor';
import { sanitizeLinkUrl } from '../../utils/markdownSecurity';
import { formatSourceItems, isMaterialSourceText } from '../../utils/sourceLabels';
import CopyButton from './CopyButton';
import MarkdownErrorBoundary from './MarkdownErrorBoundary';
import MarkdownImage from './MarkdownImage';
import MarkdownDocument from './MarkdownDocument';
import MarkdownTable from './MarkdownTable';
import './MarkdownRenderer.css';

const CodeBlock = lazy(() => import('./CodeBlock'));
const MathMarkdownDocument = lazy(() => import('./MathMarkdownDocument'));
const baseRemarkPlugins = [remarkGfm];
const baseRehypePlugins = [rehypeSlug];

const containsMath = (content) => (
  /(^|[^\\])\$\$[\s\S]+?\$\$/m.test(content)
  || /(^|[^\\])\$[^$\n]+\$/m.test(content)
);

const isCourseMaterialHeading = (children) => (
  getNodeText(children)
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .trim()
    .toLocaleLowerCase('vi-VN') === 'theo tai lieu mon hoc'
);

function HeadingRenderer({ Tag, children, courseMaterialHeadingAddon, ...props }) {
  const showCourseMaterialAddon = Boolean(
    courseMaterialHeadingAddon && isCourseMaterialHeading(children),
  );

  return (
    <>
      <Tag {...props} className="ai-answer-heading">
        {children}
      </Tag>
      {showCourseMaterialAddon && (
        <div className="ai-answer-course-material-actions">
          {courseMaterialHeadingAddon}
        </div>
      )}
    </>
  );
}

function SourcePill({ sourceText, sourceMap, onDownloadSource }) {
  const sources = formatSourceItems(sourceText, sourceMap);
  const displayText = sources.map((source) => source.label).join(', ');
  const firstDownloadable = sources.find((source) => source.id);

  return (
    <div className="ai-answer-source-pill">
      {firstDownloadable && onDownloadSource ? (
        <button
          type="button"
          className="ai-answer-source-download"
          onClick={() => onDownloadSource(firstDownloadable.id, firstDownloadable.label)}
          title="Download this source material"
        >
          {displayText}
        </button>
      ) : (
        <code>{displayText}</code>
      )}
      <CopyButton text={displayText} />
    </div>
  );
}

function ParagraphRenderer({ children, sourceMap, onDownloadSource }) {
  const text = getNodeText(children).trim();
  const resultLine = text.match(/^(Kết quả|Result)\s*[:：]\s*(.+)$/i);

  if (resultLine) {
    return (
      <div className="ai-answer-section-callout ai-answer-section-callout--result">
        <CopyButton text={text} />
        <span>{resultLine[1]}</span>
        <p>{children}</p>
      </div>
    );
  }

  if (isMaterialSourceText(text)) {
    return <SourcePill sourceText={text} sourceMap={sourceMap} onDownloadSource={onDownloadSource} />;
  }

  return <p className="ai-answer-paragraph">{children}</p>;
}

function CodeRenderer({ inline, className = '', children, ...props }) {
  const code = String(children || '');
  const hasBlockLanguage = String(className).includes('language-');
  const isBlock = !inline && (hasBlockLanguage || code.includes('\n'));

  if (!isBlock) {
    const inlineText = code.replace(/\s+/g, ' ').trim();
    const hasShortcutKey = /(?:^|[\s+])(?:ctrl|control|alt|shift|cmd|command|option|meta|enter|return|escape|esc|tab|backspace|delete|space|f\d{1,2})(?=$|[\s+])/i.test(inlineText);
    const isKeyboardShortcut = hasShortcutKey && /^[\p{L}\p{N}+\s⌘⌥⇧-]+$/u.test(inlineText);
    // Vietnamese terms wrapped in backticks (course keywords, concept names) are words,
    // not code: show them as a keyword tag in the text font instead of monospace.
    const looksLikeCode = /[=;{}"'`<>]|\w\.\w|\w\(/.test(inlineText);
    if (!isKeyboardShortcut && !looksLikeCode && /[^\x00-\x7F]/.test(inlineText) && /\p{L}/u.test(inlineText)) {
      return <span className="ai-answer-keyword">{inlineText}</span>;
    }
    return (
      <code
        {...props}
        className={`ai-answer-inline-code ${isKeyboardShortcut ? 'ai-answer-inline-code--shortcut' : ''}`.trim()}
      >
        {inlineText}
      </code>
    );
  }

  return (
    <Suspense fallback={<pre className="ai-answer-code-loading"><code>{code}</code></pre>}>
      <CodeBlock className={className}>{code}</CodeBlock>
    </Suspense>
  );
}

function getHashTarget(href) {
  const raw = String(href || '').trim();
  if (!raw) return '';
  if (raw.startsWith('#')) return raw.slice(1);
  try {
    const parsed = new URL(raw, typeof window !== 'undefined' ? window.location.href : 'http://localhost/');
    return String(parsed.hash || '').replace(/^#/, '');
  } catch {
    return '';
  }
}

function LinkRenderer({ href, children, onStudyTipStudy, ...props }) {
  const hashTarget = getHashTarget(href);
  if (hashTarget.startsWith('ai-study-tip-')) {
    const text = getNodeText(children).trim();
    const isNextLesson = /(?:bắt đầu\s+)?(?:bài|bai)\s+\d+/i.test(text);
    const className = [
      'ai-answer-study-tip',
      isNextLesson ? 'ai-answer-study-tip--lesson' : '',
      onStudyTipStudy ? '' : 'ai-answer-study-tip--disabled',
    ].filter(Boolean).join(' ');
    if (!onStudyTipStudy) {
      return <span className={className}>{children}</span>;
    }
    return (
      <button
        type="button"
        className={className}
        onClick={() => onStudyTipStudy(text)}
        title={isNextLesson ? 'Bắt đầu bài này với AI Tutor' : 'Học tiếp nội dung này với AI Tutor'}
      >
        {children}
      </button>
    );
  }

  const safeHref = sanitizeLinkUrl(href);

  if (!safeHref) {
    return <span className="ai-answer-link-disabled">{children}</span>;
  }

  const isSamePageHash = Boolean(hashTarget) && (
    safeHref.startsWith('#')
    || (() => {
      try {
        const parsed = new URL(safeHref, typeof window !== 'undefined' ? window.location.href : 'http://localhost/');
        return typeof window !== 'undefined'
          && parsed.origin === window.location.origin
          && parsed.pathname === window.location.pathname;
      } catch {
        return false;
      }
    })()
  );
  return (
    <a
      {...props}
      href={safeHref}
      className="ai-answer-link"
      target={isSamePageHash ? undefined : '_blank'}
      rel={isSamePageHash ? undefined : 'noreferrer'}
      onClick={(event) => {
        if (isSamePageHash) event.preventDefault();
        props.onClick?.(event);
      }}
    >
      {children}
    </a>
  );
}

function createMarkdownComponents({
  sourceMap,
  onStudyTipStudy,
  onDownloadSource,
  courseMaterialHeadingAddon,
}) {
  const heading = (Tag) => (props) => (
    <HeadingRenderer
      Tag={Tag}
      courseMaterialHeadingAddon={courseMaterialHeadingAddon}
      {...props}
    />
  );

  return {
    h1: heading('h2'),
    h2: heading('h3'),
    h3: heading('h3'),
    h4: heading('h4'),
    h5: heading('h4'),
    h6: heading('h4'),
    p: (props) => <ParagraphRenderer {...props} sourceMap={sourceMap} onDownloadSource={onDownloadSource} />,
    pre: ({ children }) => <>{children}</>,
    code: CodeRenderer,
    table: MarkdownTable,
    img: MarkdownImage,
    ul: ({ children }) => <ul className="ai-answer-list unordered">{children}</ul>,
    ol: ({ children }) => <ol className="ai-answer-list ordered">{children}</ol>,
    li: ({ children }) => {
      const text = getNodeText(children).trim();
      if (isMaterialSourceText(text)) {
        return (
          <li className="ai-answer-source-list-item">
            <SourcePill sourceText={text} sourceMap={sourceMap} onDownloadSource={onDownloadSource} />
          </li>
        );
      }
      return <li>{children}</li>;
    },
    blockquote: ({ children }) => (
      <blockquote className="ai-answer-quote">
        <CopyButton text={getNodeText(children).trim()} />
        {children}
      </blockquote>
    ),
    a: (props) => <LinkRenderer {...props} onStudyTipStudy={onStudyTipStudy} />,
    input: ({ checked, ...props }) => (
      <input {...props} checked={checked} className="ai-answer-task-checkbox" readOnly />
    ),
    hr: () => <hr className="ai-answer-hr" />,
  };
}

function MarkdownRenderer({
  markdown,
  streaming = false,
  sourceMap = {},
  onStudyTipStudy,
  onDownloadSource,
  hideSourceSection = false,
  headingStart = 1,
  courseMaterialHeadingAddon,
}) {
  const content = useMemo(() => {
    const normalized = normalizeAiMarkdown(markdown, { headingStart });
    return hideSourceSection ? stripSourceSection(normalized) : normalized;
  }, [headingStart, markdown, hideSourceSection]);
  const components = useMemo(
    () => createMarkdownComponents({
      sourceMap,
      onStudyTipStudy,
      onDownloadSource,
      courseMaterialHeadingAddon,
    }),
    [sourceMap, onStudyTipStudy, onDownloadSource, courseMaterialHeadingAddon],
  );
  const hasMath = useMemo(() => containsMath(content || ''), [content]);

  if (!content && !streaming) return null;

  return (
    <MarkdownErrorBoundary contentKey={content || 'stream'} fallbackText={content}>
      <div className={`ai-answer ai-answer-prose ${streaming ? 'is-streaming' : ''}`}>
        {content && hasMath ? (
          <Suspense
            fallback={(
              <MarkdownDocument
                content={content}
                components={components}
                remarkPlugins={baseRemarkPlugins}
                rehypePlugins={baseRehypePlugins}
              />
            )}
          >
            <MathMarkdownDocument content={content} components={components} />
          </Suspense>
        ) : content ? (
          <MarkdownDocument
            content={content}
            components={components}
            remarkPlugins={baseRemarkPlugins}
            rehypePlugins={baseRehypePlugins}
          />
        ) : null}
        {streaming && <span className="ai-answer-stream-cursor" aria-hidden="true" />}
      </div>
    </MarkdownErrorBoundary>
  );
}

export default memo(MarkdownRenderer);
