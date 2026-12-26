package com.dsh.mindustrylauncher.pc;

import java.util.*;

/** Small JSON parser (objects, arrays, strings, numbers, booleans, null). */
public class MiniJson{
    public static Object parse(String s) throws Exception{
        if(s == null) throw new Exception("empty json");
        Parser p = new Parser(s);
        p.ws();
        Object v = p.value();
        p.ws();
        if(p.pos < p.s.length()) throw new Exception("trailing chars at " + p.pos);
        return v;
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> parseObject(String s){
        try{
            Object o = parse(s);
            if(o instanceof Map) return (Map<String, Object>)o;
        }catch(Throwable ignored){}
        return null;
    }

    private static class Parser{
        final String s;
        int pos;

        Parser(String s){ this.s = s; }

        void ws(){
            while(pos < s.length()){
                char c = s.charAt(pos);
                if(c == ' ' || c == '\t' || c == '\r' || c == '\n') pos++;
                else break;
            }
        }

        Object value() throws Exception{
            ws();
            if(pos >= s.length()) throw new Exception("unexpected end");
            char c = s.charAt(pos);
            if(c == '{') return object();
            if(c == '[') return array();
            if(c == '"') return string();
            if(c == 't'){ expect("true"); return Boolean.TRUE; }
            if(c == 'f'){ expect("false"); return Boolean.FALSE; }
            if(c == 'n'){ expect("null"); return null; }
            return number();
        }

        void expect(String word) throws Exception{
            if(!s.startsWith(word, pos)) throw new Exception("expected " + word + " at " + pos);
            pos += word.length();
        }

        Map<String, Object> object() throws Exception{
            LinkedHashMap<String, Object> m = new LinkedHashMap<>();
            pos++; // {
            ws();
            if(pos < s.length() && s.charAt(pos) == '}'){ pos++; return m; }
            while(true){
                ws();
                if(pos >= s.length() || s.charAt(pos) != '"') throw new Exception("expected key at " + pos);
                String k = string();
                ws();
                if(pos >= s.length() || s.charAt(pos) != ':') throw new Exception("expected : at " + pos);
                pos++;
                Object v = value();
                m.put(k, v);
                ws();
                if(pos >= s.length()) throw new Exception("unexpected end in object");
                char c = s.charAt(pos);
                if(c == ','){ pos++; continue; }
                if(c == '}'){ pos++; return m; }
                throw new Exception("expected , or } at " + pos);
            }
        }

        List<Object> array() throws Exception{
            ArrayList<Object> list = new ArrayList<>();
            pos++; // [
            ws();
            if(pos < s.length() && s.charAt(pos) == ']'){ pos++; return list; }
            while(true){
                list.add(value());
                ws();
                if(pos >= s.length()) throw new Exception("unexpected end in array");
                char c = s.charAt(pos);
                if(c == ','){ pos++; continue; }
                if(c == ']'){ pos++; return list; }
                throw new Exception("expected , or ] at " + pos);
            }
        }

        String string() throws Exception{
            if(s.charAt(pos) != '"') throw new Exception("expected string at " + pos);
            pos++;
            StringBuilder sb = new StringBuilder();
            while(pos < s.length()){
                char c = s.charAt(pos++);
                if(c == '"') return sb.toString();
                if(c == '\\'){
                    if(pos >= s.length()) throw new Exception("bad escape");
                    char e = s.charAt(pos++);
                    switch(e){
                        case '"': sb.append('"'); break;
                        case '\\': sb.append('\\'); break;
                        case '/': sb.append('/'); break;
                        case 'b': sb.append('\b'); break;
                        case 'f': sb.append('\f'); break;
                        case 'n': sb.append('\n'); break;
                        case 'r': sb.append('\r'); break;
                        case 't': sb.append('\t'); break;
                        case 'u':
                            if(pos + 4 > s.length()) throw new Exception("bad unicode escape");
                            String hex = s.substring(pos, pos + 4);
                            pos += 4;
                            sb.append((char)Integer.parseInt(hex, 16));
                            break;
                        default:
                            sb.append(e);
                    }
                }else{
                    sb.append(c);
                }
            }
            throw new Exception("unterminated string");
        }

        Object number() throws Exception{
            int start = pos;
            if(pos < s.length() && (s.charAt(pos) == '-' || s.charAt(pos) == '+')) pos++;
            while(pos < s.length()){
                char c = s.charAt(pos);
                if((c >= '0' && c <= '9') || c == '.' || c == 'e' || c == 'E' || c == '-' || c == '+') pos++;
                else break;
            }
            if(start == pos) throw new Exception("unexpected char at " + pos);
            String num = s.substring(start, pos);
            try{
                if(num.indexOf('.') < 0 && num.indexOf('e') < 0 && num.indexOf('E') < 0){
                    return Long.valueOf(num);
                }
                return Double.valueOf(num);
            }catch(NumberFormatException e){
                throw new Exception("bad number: " + num);
            }
        }
    }
}
