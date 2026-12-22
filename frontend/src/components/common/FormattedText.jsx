import React from 'react';
import { Box, Typography } from '@mui/material';

const BULLET = /^\s*(?:[-•*+]|\d+[.)])\s+/;
// A short line ending in ":" ("Bắt buộc:", "Ưu tiên:") reads as a subheading.
const isHeading = (line) => line.trim().endsWith(':') && line.trim().length <= 60 && !BULLET.test(line);

/** Splits free text into blocks: headings, bullet lists and paragraphs. */
export function parseBlocks(text) {
  const blocks = [];
  String(text ?? '').split(/\r?\n/).forEach((raw) => {
    const line = raw.trim();
    if (!line) {
      blocks.push({ type: 'break' });
      return;
    }
    if (isHeading(line)) {
      blocks.push({ type: 'heading', text: line.replace(/:$/, '') });
      return;
    }
    if (BULLET.test(line)) {
      const item = line.replace(BULLET, '');
      const last = blocks[blocks.length - 1];
      if (last?.type === 'list') last.items.push(item);
      else blocks.push({ type: 'list', items: [item] });
      return;
    }
    blocks.push({ type: 'paragraph', text: line });
  });
  return blocks.filter((block, index, all) => block.type !== 'break' || (index > 0 && all[index - 1].type !== 'break'));
}

/** List items of a text, or its non-empty lines when it has no bullets (used for "Lý do nên gia nhập"). */
export function textItems(text) {
  const blocks = parseBlocks(text);
  const listed = blocks.filter((block) => block.type === 'list').flatMap((block) => block.items);
  return listed.length > 0 ? listed : blocks.filter((block) => block.type === 'paragraph').map((block) => block.text);
}

/**
 * Renders recruiter-written text the way job boards do: "-", "•" or "1." lines become lists and short lines
 * ending in ":" become subheadings. Plain text still renders as paragraphs.
 */
export default function FormattedText({ text, color = 'grey.800' }) {
  const blocks = parseBlocks(text);
  return (
    <Box sx={{ color, '& > *:first-of-type': { mt: 0 } }}>
      {blocks.map((block, index) => {
        if (block.type === 'break') return <Box key={index} sx={{ height: 8 }} />;
        if (block.type === 'heading') {
          return (
            <Typography key={index} variant="body2" fontWeight={700} color="text.primary" sx={{ mt: 1.5, mb: 0.5 }}>
              {block.text}
            </Typography>
          );
        }
        if (block.type === 'list') {
          return (
            <Box key={index} component="ul" sx={{ m: 0, pl: 2.5, '& li': { mb: 0.5, lineHeight: 1.7 } }}>
              {block.items.map((item, itemIndex) => (
                <Typography key={itemIndex} component="li" variant="body2">{item}</Typography>
              ))}
            </Box>
          );
        }
        return <Typography key={index} variant="body2" sx={{ lineHeight: 1.7, mb: 0.5 }}>{block.text}</Typography>;
      })}
    </Box>
  );
}
