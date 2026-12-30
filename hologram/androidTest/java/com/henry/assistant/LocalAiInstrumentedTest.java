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
 @Test public void actualModelAndSearch() throws Exception {
  File m=LocalAi.modelFile(InstrumentationRegistry.getInstrumentation().getTargetContext());
  assertEquals(LocalAi.MODEL_SIZE,m.length());
  AiPrompt p=new AiPrompt();
  System.out.println("HENRY_AI_QA math_begin");
  String a=LocalAi.generateRussian(m,p,"Сколько будет два плюс три? Ответь одной цифрой.","","",24);
  assertTrue("Actual math response: "+a,a.contains("5")||a.toLowerCase(Locale.ROOT).contains("пять"));
  System.out.println("HENRY_AI_QA math_ok="+a+" fruit_begin");
  String b=LocalAi.generateRussian(m,p,"Какой цвет у зрелого банана? Ответь одним словом.","","",32);
  assertTrue("Actual Russian response: "+b,b.toLowerCase(Locale.ROOT).replace('ё','е').contains("желт"));
  assertNotEquals(a,b);
  System.out.println("HENRY_LLM_REAL_ANSWERS math="+a+" fruit="+b);
  System.out.println("HENRY_AI_QA web_begin");
  WebKnowledge.Result r=WebKnowledge.search("столица Болгарии София");
  assertTrue("No public search results",r.available());
  System.out.println("HENRY_WEB_SEARCH_READY provider="+r.provider+" bytes="+r.excerpts.length());
  String c=LocalAi.generateRussian(m,p,"Назови столицу Болгарии одним словом.",r.provider,r.excerpts,32);
  assertTrue("Grounded answer: "+c,c.toLowerCase(Locale.ROOT).contains("софи"));
  System.out.println("HENRY_WEB_GROUNDED_ANSWER "+c);
 }
}
