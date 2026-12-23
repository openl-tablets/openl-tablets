package org.openl.rules.lang.xls;

import org.openl.grammar.bexgrammar.BExGrammar;
import org.openl.grammar.bexgrammar.ParseException;
import org.openl.grammar.bexgrammar.Token;
import org.openl.grammar.bexgrammar.TokenMgrError;
import org.openl.syntax.exception.SyntaxNodeException;
import org.openl.util.fast.FastStringReader;

class BExGrammarWithParsingHelp extends BExGrammar {

    private static final String ENCOUNTERED_PREFIX_EMPTY = "Encountered \"\"";
    private static final String WAS_EXPECTING = "Was expecting:";
    private static final String WAS_EXPECTING_ONE_OF = "Was expecting one of:";

    /**
     * Tells how to use a keyword, such as {@code and}, as a name, when the parser stopped at it: in back quotes, as
     * {@code `and`}. Nothing is told about any other token.
     */
    static String keywordHint(Token token) {
        if (token == null || token.kind == IDENTIFIER || token.image == null || token.image.isEmpty()
                || !token.image.chars().allMatch(Character::isLetter)) {
            return "";
        }
        return " '%1$s' is a keyword. To use it as a name, write it in back quotes: `%1$s`.".formatted(token.image);
    }

    private static String addEscapes(String str) {
        var retval = new StringBuilder();
        for (var i = 0; i < str.length(); i++) {
            var ch = str.charAt(i);
            switch (ch) {
                case 0 -> {
                    // a NUL character is left out
                }
                case '\b' -> retval.append("\\b");
                case '\t' -> retval.append("\\t");
                case '\n' -> retval.append("\\n");
                case '\f' -> retval.append("\\f");
                case '\r' -> retval.append("\\r");
                default -> {
                    if (ch < 0x20 || ch > 0x7e) {
                        var s = "0000" + Integer.toString(ch, 16);
                        retval.append("\\u").append(s.substring(s.length() - 4));
                    } else {
                        retval.append(ch);
                    }
                }
            }
        }
        return retval.toString();
    }

    @Override
    public void parseTopNode(String type) {
        try {
            switch (type) {
                case "method.body" -> parseTopNodeInternal();
                case "method.header" -> parseMethodHeader();
                case "module" -> parseModuleInternal();
                case "param.declaration" -> parseParamDeclaration();
                case "type" -> parseType();
                default -> {
                    // other node types have nothing to parse
                }
            }
        } catch (ParseException pe) {
            var sne = reparseTokens();
            if (sne == null) {
                var msg = pe.getMessage();
                var pos = pos(pe.currentToken);
                if (msg.startsWith(ENCOUNTERED_PREFIX_EMPTY) && pe.currentToken.next != null) {
                    msg = "Encountered \"" + pe.currentToken.next + "\"" + msg
                            .substring(ENCOUNTERED_PREFIX_EMPTY.length());
                    pos = pos(pe.currentToken.next);
                } else if (msg.contains(WAS_EXPECTING) || msg.contains(WAS_EXPECTING_ONE_OF)) {
                    pos = pos(pe.currentToken.next);
                }
                // The tokens any of which could follow tell nothing the place the parser stopped at does not: a
                // single expected token, such as a missing ")", stays
                var oneOf = msg.indexOf(WAS_EXPECTING_ONE_OF);
                if (oneOf >= 0) {
                    msg = msg.substring(0, oneOf).trim();
                }
                sne = new SyntaxNodeException(msg + keywordHint(pe.currentToken.next), null, pos, module);
            }
            syntaxError = sne;
        } catch (TokenMgrError err) {
            var loc = pos(err.getMessage(), token);

            syntaxError = new SyntaxNodeException(err.getMessage(), null, loc, module);
        } catch (Exception e) {
            syntaxError = new SyntaxNodeException("Failed to parse an expression.", e, pos(token), module);
        }
    }

    private SyntaxNodeException reparseTokens() {

        var be = new BExGrammar();

        be.setModule(module);
        be.ReInit(new FastStringReader(module.getCode()));

        var bm = new BracketMatcher();

        while (true) {

            Token t;
            try {
                t = be.getNextToken();
            } catch (TokenMgrError err) {
                var loc = pos(err.getMessage(), token);

                return new SyntaxNodeException(err.getMessage(), null, loc, module);
            }
            if (t.kind == EOF) {
                break;
            }

            var bso = bm.addToken(t.image, t);
            if (bso != null) {
                return switch (bso.getErrorCode()) {
                    case UNEXPECTED -> new SyntaxNodeException(
                            "Unexpected bracket '%s'".formatted(addEscapes(t.image)), null, pos(t), module);
                    case MISMATCHED -> {
                        var t2 = (Token) bso.getId();
                        var message = "Mismatched: opened with '%s' and closed with '%s'".formatted(
                                addEscapes(t2.image.substring(0, 1)),
                                addEscapes(t.image));
                        yield new SyntaxNodeException(message, null, pos(t2, t), module);
                    }
                    case UNMATCHED -> throw new IllegalStateException("UNMATCHED error type shouldn't appear here");
                };
            }
        }

        var bso = bm.checkAtTheEnd();
        if (bso != null) {
            var t = (Token) bso.getId();

            var message = "Need to close '%s'".formatted(addEscapes(t.image));

            return new SyntaxNodeException(message, null, pos(t), module);

        }

        return null;
    }

}
