package rs.ac.bg.etf.pp1;

import java.util.ArrayList;
import java.util.List;
import java.util.Stack;

import rs.ac.bg.etf.pp1.ast.*;
import rs.etf.pp1.symboltable.concepts.Struct;
import rs.etf.pp1.symboltable.concepts.Obj;

public class ActParCounter extends VisitorAdaptor {
	List<Struct> finalActParList;
	
	Stack<List<Struct>> actParLists = new Stack<>();
	
	@Override
	public void visit(ActParsBegin actPars) {
		actParLists.push(new ArrayList<>());
	}
	
	@Override
	public void visit(ActPar actPar) {
		actParLists.peek().add(actPar.getExpr().struct);
	}
	
	@Override
	public void visit(ActPars_arg actPars) {
		finalActParList = actParLists.pop();
	}
	public void visit(ActPars_noArg actPars) {
		finalActParList = actParLists.pop();
	}
}
