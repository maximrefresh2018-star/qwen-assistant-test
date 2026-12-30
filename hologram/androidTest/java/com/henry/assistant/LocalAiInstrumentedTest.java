package com.henry.assistant;
import static org.junit.Assert.*;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.File;
import java.util.Locale;
@RunWith(AndroidJUnit4.class)
public class LocalAiInstrumentedTest {
 private File model(){
  File m=LocalAi.modelFile(InstrumentationRegistry.getInstrumentation().getTargetContext());
  assertEquals(LocalAi.MODEL_SIZE,m.length());return m;
 }
 @Test public void actualModelAndRussianAnswer() throws Exception {
  File m=model(); AiPrompt p=new AiPrompt();
  System.out.println("HENRY_AI_QA math_begin");
  String a=LocalAi.generateRussian(m,p,"Сколько будет два плюс три? Ответь одной цифрой.","","",24);
  assertTrue("Actual math response: "+a,a.contains("5")||a.toLowerCase(Locale.ROOT).contains("пять"));
  System.out.println("HENRY_AI_QA math_ok="+a+" fruit_begin");
  // Specify the outer peel rather than the flesh; both can be different colors.
  String q="Какого цвета обычно кожура спелого банана?";
  assertTrue(WebKnowledge.wantsSearch(q));
  String b=new LocalAi(InstrumentationRegistry.getInstrumentation().getTargetContext()).reply(q,()->true);
  assertTrue("Actual source missing: "+b,b.contains("Источник:"));
  assertTrue("Actual Russian response: "+b,b.toLowerCase(Locale.ROOT).replace('ё','е').contains("желт"));
  assertNotEquals(a,b);
  System.out.println("HENRY_LLM_REAL_ANSWERS math="+a+" fruit="+b);
 }
 @Test public void actualWebSearchAndGroundedAnswer() throws Exception {
  File m=model(); AiPrompt p=new AiPrompt();
  System.out.println("HENRY_AI_QA web_begin");
  WebKnowledge.Result r=WebKnowledge.search("столица Болгарии София");
  assertTrue("No public search results",r.available());
  System.out.println("HENRY_WEB_SEARCH_READY provider="+r.provider+" bytes="+r.excerpts.length());
  String c=LocalAi.generateRussian(m,p,"Назови столицу Болгарии одним словом.",r.provider,r.excerpts,32);
  assertTrue("Grounded answer: "+c,c.toLowerCase(Locale.ROOT).contains("софи"));
  System.out.println("HENRY_WEB_GROUNDED_ANSWER "+c);
 }
}
